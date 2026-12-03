package techbuild

/** Compare after replacing the slot, so an old incompatible choice cannot hide its replacement. */
fun componentOption(candidate:Product,selected:List<Product>,rules:List<Rule>):ComponentOption {
    val base=selected.filter { it.category!=candidate.category }
    val before=validateBuild(base,rules)
    val after=validateBuild(base+candidate,rules)
    return ComponentOption(candidate,
        after.errors.filter { it !in before.errors },
        after.warnings.filter { !it.startsWith("Не выбраны:") && it !in before.warnings })
}

/** Compatibility is evaluated before pagination; every page shares the same filtered total. */
fun componentPage(candidates:List<Product>,selected:List<Product>,rules:List<Rule>,input:ComponentQuery):ComponentPage {
    need(input.category in coreSlots,message="Неизвестный слот конфигуратора")
    val options=candidates.asSequence().filter { it.active && it.category==input.category }
        .filter { !input.inStock || it.stock>0 }
        .filter { input.search.isBlank() || (it.name+" "+it.brand).contains(input.search.trim().take(200),ignoreCase=true) }
        .sortedWith(compareBy<Product> { it.price<=0 }.thenBy { it.name }.thenBy { it.id })
        .map { componentOption(it,selected,rules) }.toList()
    val conflicts=options.count { input.compatibleOnly && it.errors.isNotEmpty() }
    val unknown=options.count { input.compatibleOnly && !input.includeUnknown && it.errors.isEmpty() && it.warnings.isNotEmpty() }
    val visible=options.filter { !input.compatibleOnly || (it.errors.isEmpty() && (input.includeUnknown || it.warnings.isEmpty())) }
    val size=input.size.coerceIn(1,100)
    val pages=maxOf(1,(visible.size+size-1)/size)
    val page=input.page.coerceIn(1,pages)
    return ComponentPage(visible.drop((page-1)*size).take(size),visible.size,page,pages,conflicts,unknown)
}
