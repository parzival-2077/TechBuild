package techbuild

import kotlin.test.*

class ComponentSelectionEdgeTest {
    private fun candidate(id:Long)=BuildFixtures.product("cpu",id,"socket" to "AM5","family" to "Raphael","power_w" to 120)
    @Test fun unsupportedCategoryIsRejectedBeforeSelection() {
        val error=assertFailsWith<ApiFailure> { componentPage(emptyList(),emptyList(),emptyList(),ComponentQuery("monitor")) }
        assertEquals(400,error.code)
    }
    @Test fun zeroAndNegativePaginationCannotHideTheFirstItem() {
        val items=(1L..4L).map(::candidate)
        for(page in listOf(0,-1,Int.MIN_VALUE)) {
            val result=componentPage(items,emptyList(),emptyList(),ComponentQuery("cpu",page=page,size=0))
            assertEquals(1,result.page);assertEquals(4,result.pages);assertEquals(listOf(1L),result.items.map { it.product.id })
        }
    }
    @Test fun pageBeyondLastIsClampedToTheLastAvailablePage() {
        val result=componentPage((1L..5L).map(::candidate),emptyList(),emptyList(),ComponentQuery("cpu",page=Int.MAX_VALUE,size=2))
        assertEquals(3,result.page);assertEquals(3,result.pages);assertEquals(listOf(5L),result.items.map { it.product.id })
    }
    @Test fun callerCannotRequestAnUnboundedPage() {
        val result=componentPage((1L..150L).map(::candidate),emptyList(),emptyList(),ComponentQuery("cpu",size=Int.MAX_VALUE))
        assertEquals(150,result.total);assertEquals(100,result.items.size);assertEquals(2,result.pages)
    }
    @Test fun emptyResultsStillHaveAValidFirstPage() {
        val result=componentPage(emptyList(),emptyList(),emptyList(),ComponentQuery("cpu",page=999))
        assertEquals(0,result.total);assertEquals(1,result.page);assertEquals(1,result.pages);assertTrue(result.items.isEmpty())
    }
    @Test fun nameAndBrandSearchIgnoreCaseAndOuterWhitespace() {
        val items=listOf(candidate(1).copy(name="Ryzen 5",brand="AMD"),candidate(2).copy(name="Core i5",brand="Intel"))
        for(search in listOf(" ryZEN "," amd ")) {
            val result=componentPage(items,emptyList(),emptyList(),ComponentQuery("cpu",search=search))
            assertEquals(listOf(1L),result.items.map { it.product.id })
        }
    }
    @Test fun archivedAndWrongCategoryItemsNeverLeakThroughAllMode() {
        val items=listOf(candidate(1),candidate(2).copy(active=false),candidate(3).copy(category="ram"))
        val result=componentPage(items,emptyList(),emptyList(),ComponentQuery("cpu",compatibleOnly=false,includeUnknown=true))
        assertEquals(listOf(1L),result.items.map { it.product.id });assertEquals(1,result.total)
    }
    @Test fun stockFilterIsOptionalAndDoesNotMutateTheCatalog() {
        val items=listOf(candidate(1).copy(stock=0),candidate(2))
        assertEquals(2,componentPage(items,emptyList(),emptyList(),ComponentQuery("cpu")).total)
        assertEquals(listOf(2L),componentPage(items,emptyList(),emptyList(),ComponentQuery("cpu",inStock=true)).items.map { it.product.id })
        assertEquals(0,items.first().stock)
    }
    @Test fun equalNamesUseStableIdOrderingAndUnknownPriceComesLast() {
        val items=listOf(candidate(3).copy(name="Same"),candidate(1).copy(name="Same"),candidate(2).copy(name="A",price=0))
        val result=componentPage(items,emptyList(),emptyList(),ComponentQuery("cpu"))
        assertEquals(listOf(1L,3L,2L),result.items.map { it.product.id })
    }
    @Test fun optionWarningsExcludeMissingUnrelatedSlots() {
        val option=componentOption(candidate(1),emptyList(),emptyList())
        assertTrue(option.warnings.isEmpty());assertTrue(option.errors.isEmpty())
    }
}
