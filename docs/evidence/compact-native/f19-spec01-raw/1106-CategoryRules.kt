package com.saldovault.core

/** Category identity remains stable when renamed; parents are presentation, not ledger accounts. */
object CategoryRules {
    fun validate(category:Category,existing:List<Category>) {
        require(category.id.isNotBlank()&&category.id.length<=160)
        require(category.english.isNotBlank()&&category.english.length<=60) { "Enter an English name of 1 to 60 characters." }
        require(category.arabic.isNotBlank()&&category.arabic.length<=60) { "Enter an Arabic name of 1 to 60 characters." }
        require(category.icon.isNotBlank()&&category.icon.length<=160&&category.notes.length<=1000)
        require(category.revision>=1&&(category.archivedAt==null||category.archivedAt>=0))
        require(Regex("#[0-9a-fA-F]{6}").matches(category.accent)) { "Enter a colour as #RRGGBB, for example #D9B76A." }
        require(category.aliases.size<=100&&category.aliases.all { it.isNotBlank()&&it.length<=100 })
        val names=listOf(category.english,category.arabic).map(CategoryResolver::normalize)
        require(existing.filter { it.id!=category.id }.none { other->listOf(other.english,other.arabic).map(CategoryResolver::normalize).any { it in names } }) { "A category with this name already exists" }
        val byId=(existing.filter { it.id!=category.id }+category).associateBy { it.id }
        var parent=category.parentId;val seen=mutableSetOf(category.id)
        while(parent!=null) {
            require(seen.add(parent)) { "Category parents cannot form a cycle" }
            parent=requireNotNull(byId[parent]) { "Parent category does not exist" }.parentId
        }
    }
    fun validateAll(categories:List<Category>) {
        require(categories.map { it.id }.distinct().size==categories.size)
        categories.forEach { validate(it,categories) }
    }
}
