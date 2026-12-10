import ru.mesh.expressive.shared.*
import ru.mesh.expressive.data.repository.FamilyReadGate
fun main() {
    var n=0
    fun case(ok:Boolean) { check(ok); n++ }
    val gate=FamilyReadGate()
    case(gate.enterRead()); case(gate.enterRead()); case(!gate.enterSwitch())
    gate.leaveRead(); case(!gate.enterSwitch()); gate.leaveRead()
    case(gate.enterSwitch()); case(!gate.enterRead()); case(!gate.enterSwitch())
    gate.leaveSwitch(); case(gate.enterRead()); gate.leaveRead(); case(gate.enterSwitch()); gate.leaveSwitch()
    case(chooseFamilyChild(listOf(10L,20L),20L,null)==20L)
    case(chooseFamilyChild(listOf(10L,20L),20L,10L)==10L)
    case(chooseFamilyChild(listOf(10L,20L),20L,99L)==null)
    case(chooseFamilyChild(listOf(0L,-2L,10L,10L),0L,null)==10L)
    case(chooseFamilyChild(emptyList(),20L,null)==null)
    case(nextFamilyChild(listOf(10L,20L),10L,1)==20L)
    case(nextFamilyChild(listOf(10L,20L),10L,-1)==20L)
    case(nextFamilyChild(listOf(10L,20L,30L),10L,-1)==30L)
    case(nextFamilyChild(listOf(10L),10L,1)==null)
    case(nextFamilyChild(listOf(10L,20L),99L,1)==null)
    println("Family gate and selection: $n passed")
}
