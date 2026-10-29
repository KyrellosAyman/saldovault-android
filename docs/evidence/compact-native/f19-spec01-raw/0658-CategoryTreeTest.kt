package com.saldovault.app

import com.saldovault.core.Category
import org.junit.Assert.*
import org.junit.Test

class CategoryTreeTest {
    private fun category(id:String,parent:String?=null)=Category(id,id,"فئة $id","lucide:wallet","#12AB34",emptyList(),parent)
    @Test fun treeKeepsParentsBeforeChildrenAndEveryStableIdentity() {
        val rows=listOf(category("child","parent"),category("other"),category("parent"),category("grandchild","child"))
        val tree=categoryTree(rows)
        assertEquals(listOf("other","parent","child","grandchild"),tree.map { it.first.id })
        assertEquals(listOf(0,0,1,2),tree.map { it.second });assertEquals(rows.toSet(),tree.map { it.first }.toSet())
    }
    @Test fun deepTreesHaveNoRecursionOrProductCapAndInvalidOrphansRemainVisible() {
        val rows=(0..2000).map { category("c$it",if(it==0)null else"c${it-1}") }
        val tree=categoryTree(rows)
        assertEquals(2001,tree.size);assertEquals(2000,tree.last().second)
        assertEquals(2,categoryTree(listOf(category("a","b"),category("b","a"))).size)
        assertEquals(0,categoryTree(listOf(category("orphan","absent"))).single().second)
    }
    @Test fun hierarchyAndIdentityErrorsHaveUsefulArabicFeedback() {
        for(raw in listOf("Category identity conflicts with existing data","Category parents cannot form a cycle","Parent category does not exist")) {
            assertFalse(operationFailureMessage(raw,true).contains(raw));assertTrue(operationFailureMessage(raw,true).any { it in '\u0600'..'\u06ff' })
        }
    }
}
