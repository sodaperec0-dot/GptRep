import ru.mesh.expressive.shared.ReMeshCredential
import ru.mesh.expressive.ui.layout.DashboardLayout
import ru.mesh.expressive.ui.layout.DashboardBlockStyle
import ru.mesh.expressive.ui.theme.normalizeHex

fun main() {
    val code = "a".repeat(43)
    check(ReMeshCredential.parse(code) == code)
    check(ReMeshCredential.parse(" https://diktan.ru/#$code ") == code)
    for (bad in listOf("http://diktan.ru/#$code", "https://diktan.ru.evil.com/#$code", "https://diktan.ru@evil.com/#$code", "https://diktan.ru/?x=1#$code", "https://diktan.ru/#${code}x", "")) check(ReMeshCredential.parse(bad) == null)
    check(ReMeshCredential.invite(code) == "https://diktan.ru/#$code")
    check(normalizeHex(" #aB12ef ") == "AB12EF")
    check(normalizeHex("#123") == null)
    val layout = DashboardLayout.decode("").move("DAY", 1).toggle("VACATIONS").customize("DAY", DashboardBlockStyle(0x123456, 75))
    check(DashboardLayout.decode(layout.encode()) == layout)
    val account = ru.mesh.expressive.data.remote.VipMember("0123456789ab", "owner", "pro", 0, 1)
    check(account.canAdminister && !account.copy(banned=true).canAdminister && !account.copy(role="member").canAdminister)
    println("Shared smoke: recovery, adversarial URLs, HEX, dashboard round trip passed")
}
