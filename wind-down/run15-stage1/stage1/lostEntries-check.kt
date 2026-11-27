object G {
    fun lostEntries(prodM: Map<String, Int>, bM: Map<String, Int>): Map<String, Int> =
        prodM.mapNotNull { (k, n) -> val d = n - (bM[k] ?: 0); if (d > 0) k to d else null }.toMap()
}
fun main() {
    val r1 = G.lostEntries(mapOf("a" to 2, "b" to 1), mapOf("a" to 1, "b" to 1))
    val r2 = G.lostEntries(mapOf("a" to 2), mapOf("a" to 2))
    val r3 = G.lostEntries(mapOf("a" to 1), mapOf("a" to 3))
    val r4 = G.lostEntries(mapOf("a" to 1), emptyMap())
    val oldSetLogic = mapOf("a" to 2).keys.containsAll(mapOf("a" to 1).keys) // what the label-set check saw
    println("repeatedLoss=$r1 (expect {a=1}) equal=$r2 (expect {}) Bbetter=$r3 (expect {}) absent=$r4 (expect {a=1}) oldSetCheckMissedIt=$oldSetLogic")
    check(r1 == mapOf("a" to 1) && r2.isEmpty() && r3.isEmpty() && r4 == mapOf("a" to 1))
    println("lostEntries OK")
}
