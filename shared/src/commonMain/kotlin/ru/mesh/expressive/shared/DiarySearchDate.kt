package ru.mesh.expressive.shared

private fun monthLength(year:Int, month:Int):Int = when(month) {
    2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
    4,6,9,11 -> 30
    else -> 31
}
private fun dayBound(raw:String, upper:Boolean):String? {
    val s=raw.trim()
    if (!Regex("[0-9]{4}-[0-9]{2}(-[0-9]{2})?").matches(s)) return null
    val y=s.substring(0,4).toInt(); val m=s.substring(5,7).toInt()
    if(y !in 1..9999 || m !in 1..12) return null
    val last=monthLength(y,m)
    if(s.length==10) return s.takeIf { s.substring(8).toInt() in 1..last }
    return "$s-${(if(upper) last else 1).toString().padStart(2,'0')}"
}
internal fun matchesDiaryDate(date:String, from:String, until:String):Boolean {
    if(from.isBlank() && until.isBlank()) return true
    val day=dayBound(date,false)?.takeIf { date.trim().length==10 } ?: return false
    val low=if(from.isBlank()) "0000-01-01" else dayBound(from,false) ?: return false
    val high=if(until.isBlank()) "9999-12-31" else dayBound(until,true) ?: return false
    return day >= low && day <= high
}
