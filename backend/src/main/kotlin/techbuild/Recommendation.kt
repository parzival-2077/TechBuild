package techbuild

fun recommend(catalog:List<Product>,input:RecommendationInput,rules:List<Rule>):RecommendationResult {
    need(input.budget in 100..100_000_000_00L && input.purpose in listOf("gaming","work","editing","server"),message="Укажите бюджет и назначение")
    val candidates=catalog.filter { it.active && it.stock>0 && it.price>0 }.groupBy { it.category }
    val absent=coreSlots.filter { candidates[it].isNullOrEmpty() }
    if(absent.isNotEmpty()) return RecommendationResult(emptyList(),null,"Нет доступных компонентов: ${absent.joinToString { slotNames[it]?:it }}")
    val slots=listOf("cpu","motherboard","ram","case","cooler","gpu","psu","storage")
    var nodes=0;var best:List<Product>?=null;var score=Double.NEGATIVE_INFINITY
    fun quality(ps:List<Product>):Double = ps.sumOf { p ->
        val weight=when(input.purpose) { "gaming" -> if(p.category=="gpu")4.0 else if(p.category=="cpu")2.0 else 1.0;"editing" -> if(p.category in listOf("cpu","ram","storage"))2.5 else 1.0;"server"->if(p.category in listOf("ram","storage"))3.0 else 1.0;else->1.0 }
        // Price allocation is a budget heuristic, not an FPS/performance benchmark.
        kotlin.math.ln(1.0+p.price)*weight
    }
    fun walk(selected:List<Product>,depth:Int,total:Long) {
        if(nodes++>=20000) return
        if(depth==slots.size) { val check=validateBuild(selected,rules); if(check.compatible) { val candidate=quality(selected); if(candidate>score) { score=candidate;best=selected.toList() } };return }
        for(p in candidates.getValue(slots[depth]).sortedBy { it.price }.take(60)) {
            if(total+p.price>input.budget) continue
            val next=selected+p
            if(validateBuild(next,rules).errors.isNotEmpty()) continue
            walk(next,depth+1,total+p.price)
            if(nodes>=20000) break
        }
    }
    walk(emptyList(),0,0)
    return best?.let { RecommendationResult(it,validateBuild(it,rules),"Подбор по бюджету и назначению. Производительность в конкретных программах не измерялась.") }?:RecommendationResult(emptyList(),null,"Не удалось подобрать полностью проверенную конфигурацию в пределах бюджета. Проверьте наличие и полноту характеристик или увеличьте бюджет.")
}
