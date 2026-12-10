package ru.mesh.expressive.data.repository

/** Non-blocking, exclusive profile transition. Existing operations must finish before switching. */
internal class FamilyReadGate {
    private var readers = 0
    private var switching = false
    @Synchronized fun enterRead(): Boolean {
        if (switching) return false
        readers++
        return true
    }
    @Synchronized fun leaveRead() { check(readers > 0); readers-- }
    @Synchronized fun enterSwitch(): Boolean {
        if (switching || readers != 0) return false
        switching = true
        return true
    }
    @Synchronized fun leaveSwitch() { check(switching); switching = false }
}
