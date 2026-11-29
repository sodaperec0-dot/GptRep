package ru.mesh.expressive.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** ReMesh symbols share a 24 dp grid with rounded, tintable strokes. */
internal object ReMeshIcons {
    val AcUnit by lazy { glyph("AcUnit", "M12 3v18M4 7l16 10M4 17 20 7m-10-2 2 2 2-2m-4 14 2-2 2 2") }
    val AccessTime by lazy { glyph("AccessTime", "M20 12a8 8 0 1 1-16 0 8 8 0 1 1 16 0z M12 7v5l4 2") }
    val AccountCircle by lazy { glyph("AccountCircle", "M20 12a8 8 0 1 1-16 0 8 8 0 1 1 16 0z M14.5 9a2.5 2.5 0 1 1-5 0 2.5 2.5 0 1 1 5 0z M7 17q1.8-4 5-4t5 4") }
    val Add by lazy { glyph("Add", "M5 12h14m-7-7v14") }
    val AddAPhoto by lazy { glyph("AddAPhoto", "M4 8h4l2-3h3m7 7v8H4V8m11 6a3 3 0 1 1-6 0 3 3 0 1 1 6 0z m3-11v6m-3-3h6") }
    val AddTask by lazy { glyph("AddTask", "M13 20h-8V5h14v7m-11-3h7m-7 4h4m5 1v6m-3-3h6") }
    val Alarm by lazy { glyph("Alarm", "M19 13a7 7 0 1 1-14 0 7 7 0 1 1 14 0z M12 9v4l3 2M4 6l3-3m10 0 3 3m-3 13 2 2M7 19l-2 2") }
    val ArrowBack by lazy { glyph("ArrowBack", "M19 12H5m0 0 6-6m-6 6 6 6", mirror = true) }
    val ArrowDownward by lazy { glyph("ArrowDownward", "M12 5v14m0 0-6-6m6 6 6-6") }
    val ArrowForward by lazy { glyph("ArrowForward", "M5 12h14m0 0-6-6m6 6-6 6", mirror = true) }
    val ArrowUpward by lazy { glyph("ArrowUpward", "M12 19V5m0 0-6 6m6-6 6 6") }
    val Assignment by lazy { glyph("Assignment", "M8 5H5v16h14V5h-3m-8 3h8V4H8zm0 4h8m-8 4h5") }
    val AssignmentTurnedIn by lazy { glyph("AssignmentTurnedIn", "M8 5H5v16h14V5h-3m-8 3h8V4H8zm0 7 2 2 5-5") }
    val AttachFile by lazy { glyph("AttachFile", "M9 15l6-6c2-2 0-4-2-2l-7 7a4 4 0 0 0 6 6l7-7a6 6 0 0 0-8-8l-7 7") }
    val BrokenImage by lazy { glyph("BrokenImage", "M4 5h16v14H4zm0 7 5 2 3-5 3 3 5-2") }
    val BugReport by lazy { glyph("BugReport", "M7 9q0-4 5-4t5 4v7q0 4-5 4t-5-4zm0 2h10M12 11v8M9 5 7 3m8 2 2-2M4 9l3 2m-3 3h3m-3 5 3-2m10-6 3-2m-3 5h3m-3 3 3 2") }
    val Cake by lazy { glyph("Cake", "M4 12h16v8H4zm0 4q2 2 4 0 2 2 4 0 2 2 4 0 2 2 4 0M8 12V8m4 4V8m4 4V8M8 5h.01m4 0h.01m4 0h.01") }
    val Calculate by lazy { glyph("Calculate", "M6 4h12v16H6zm3 3h6m-6 5h2m-1-1v2m4-1h2m-7 4 2 2m0-2-2 2m5-2h2m-2 2h2") }
    val CalendarMonth by lazy { glyph("CalendarMonth", "M5 6h14q1 0 1 1v12q0 1-1 1H5q-1 0-1-1V7q0-1 1-1z M8 3v5m8-5v5M4 10h16 M8 14h.01m4 0h.01m4 0h.01m-8 3h.01m4 0h.01m4 0h.01") }
    val CalendarToday by lazy { glyph("CalendarToday", "M6 5h12q2 0 2 2v11q0 2-2 2H6q-2 0-2-2V7q0-2 2-2z M8 3v4m8-4v4M4 10h16 M8 14h3m2 0h3m-8 3h3") }
    val CameraAlt by lazy { glyph("CameraAlt", "M4 7h4l1.5-3h5L16 7h4v13H4zm11 6a3 3 0 1 1-6 0 3 3 0 1 1 6 0z") }
    val CardGiftcard by lazy { glyph("CardGiftcard", "M4 10h16v10H4zm-1-4h18v4H3zm9 0v14m0-14c-1-4-5-5-5-2 0 2 2 2 5 2zm0 0c1-4 5-5 5-2 0 2-2 2-5 2z") }
    val Check by lazy { glyph("Check", "M5 12l4 4L19 6") }
    val CheckCircle by lazy { glyph("CheckCircle", "M20 12a8 8 0 1 1-16 0 8 8 0 1 1 16 0z m-12 0 2.5 2.5 5-5") }
    val CheckCircleOutline by lazy { glyph("CheckCircleOutline", "M20 12a8 8 0 1 1-16 0 8 8 0 1 1 16 0z m-12 0 2.5 2.5 5-5") }
    val ChevronLeft by lazy { glyph("ChevronLeft", "M14 5l-7 7 7 7", mirror = true) }
    val ChevronRight by lazy { glyph("ChevronRight", "M10 5l7 7-7 7", mirror = true) }
    val Circle by lazy { glyph("Circle", "M12 12h.01", width = 7f) }
    val Clear by lazy { glyph("Clear", "M6 6l12 12M18 6 6 18") }
    val Close by lazy { glyph("Close", "M6 6l12 12M18 6 6 18") }
    val CloudOff by lazy { glyph("CloudOff", "M5 17q-4-1-2-5 1-2 4-2m2-2q2-4 6-2 3 1 3 5 4 0 3 4l-1 2M4 4l16 16m-6-3H7") }
    val Comment by lazy { glyph("Comment", "M4 5h16v12H9l-5 3zm3 4h10m-10 4h6") }
    val ContentCopy by lazy { glyph("ContentCopy", "M8 8h11v12H8zM5 16H4V4h11v1") }
    val Contrast by lazy { glyph("Contrast", "M20 12a8 8 0 1 1-16 0 8 8 0 1 1 16 0z M12 4v16m1.5-5.7 4-4m-4 7.8 4.8-4.8") }
    val CreditCard by lazy { glyph("CreditCard", "M4 6h16v12H4zm0 4h16m-12 4h4m4 0h2") }
    val DarkMode by lazy { glyph("DarkMode", "M19 15q-5.5 2-9-2.5Q7 8 10 4q-6 2-6 8a8 8 0 0 0 15 3z m-3-9v4m-2-2h4") }
    val Dashboard by lazy { glyph("Dashboard", "M4 4h7v7H4zm11 0h5v7h-5zM4 15h7v5H4zm11 0h5v5h-5z") }
    val Delete by lazy { glyph("Delete", "M5 7h14M9 7V4h6v3M7 7l1 13h8l1-13m-6 3v7m2-7v7") }
    val DeleteOutline by lazy { glyph("DeleteOutline", "M5 7h14M9 7V4h6v3M7 7l1 13h8l1-13m-6 3v7m2-7v7") }
    val DeleteSweep by lazy { glyph("DeleteSweep", "M4 6h12M7 6V4h6v2m-7 0 1 14h7l1-14m-5 4v6m8-6h3m-3 4h4m-4 4h3") }
    val Description by lazy { glyph("Description", "M6 3h8l4 4v14H6zm8 0v5h4M9 12h6m-6 4h6") }
    val DoneAll by lazy { glyph("DoneAll", "M3 12l4 4 9-9m-4 9 9-9") }
    val Download by lazy { glyph("Download", "M12 3v12m-4-4 4 4 4-4M5 16v4h14v-4") }
    val EditNote by lazy { glyph("EditNote", "M12 5H5q-1 0-1 1v13q0 1 1 1h11m-9-11h4m-4 4h3m2 5 1-4 6-6 3 3-6 6z m6-9 3 3") }
    val EmojiEvents by lazy { glyph("EmojiEvents", "M8 4h8v5a4 4 0 0 1-8 0z M8 6H4v2q0 4 5 4m7-6h4v2q0 4-5 4m-3 1v5m-4 2h8") }
    val Error by lazy { glyph("Error", "M20 12a8 8 0 1 1-16 0 8 8 0 1 1 16 0z M12 8v5m0 3h.01") }
    val ErrorOutline by lazy { glyph("ErrorOutline", "M20 12a8 8 0 1 1-16 0 8 8 0 1 1 16 0z M12 8v5m0 3h.01") }
    val EventAvailable by lazy { glyph("EventAvailable", "M6 5h12q2 0 2 2v11q0 2-2 2H6q-2 0-2-2V7q0-2 2-2z M8 3v4m8-4v4M4 10h16m-11 5 2 2 4-4") }
    val EventBusy by lazy { glyph("EventBusy", "M5 5h14q1 0 1 2v12q0 1-1 1H5q-1 0-1-1V7q0-2 1-2z M8 3v4m8-4v4M4 10h16m-10 3 4 4m0-4-4 4") }
    val ExpandLess by lazy { glyph("ExpandLess", "M6 15l6-6 6 6") }
    val ExpandMore by lazy { glyph("ExpandMore", "M6 9l6 6 6-6") }
    val Face by lazy { glyph("Face", "M20 12a8 8 0 1 1-16 0 8 8 0 1 1 16 0z M4 10q4 0 6-4 2 4 10 4m-11 2h.01m6 0h.01m-5 3q2 2 4 0") }
    val FiberManualRecord by lazy { glyph("FiberManualRecord", "M12 12h.01", width = 6f) }
    val FilterListOff by lazy { glyph("FilterListOff", "M4 6h16m-14 5h12m-9 5h6M4 4l16 16") }
    val FolderOpen by lazy { glyph("FolderOpen", "M4 18V6h6l2 2h8v3m-16 7h14l3-7H7z") }
    val FolderZip by lazy { glyph("FolderZip", "M4 6h6l2 2h8v11H4zm10 2v3h2v3h-2v3") }
    val Grade by lazy { glyph("Grade", "M4 5h16v14H4z M12 9H8.5L8 12h2q1.6 0 1.6 1.5T10 15H8m6.4-2.5 1.3 1.5 2.2-2.9") }
    val Group by lazy { glyph("Group", "M13 8a3 3 0 1 1-6 0 3 3 0 1 1 6 0z M4 19v-1q0-4 6-4t6 4v1m0-14a3 3 0 0 1 0 6m2 3q3 1 3 4v1") }
    val Groups by lazy { glyph("Groups", "M14.5 8a2.5 2.5 0 1 1-5 0 2.5 2.5 0 1 1 5 0z M7 18q0-4 5-4t5 4m-12-11a2 2 0 1 0 0 4m14-4a2 2 0 1 1 0 4M3 17q0-3 3-3m15 3q0-3-3-3") }
    val HelpOutline by lazy { glyph("HelpOutline", "M20 12a8 8 0 1 1-16 0 8 8 0 1 1 16 0z M10 9q0-2 2-2 3 0 3 2 0 1-1.5 2L12 12v1m0 3h.01") }
    val History by lazy { glyph("History", "M5 10a7 7 0 1 1 1 7m-1-11v4h4m3-2v5l3 2") }
    val Home by lazy { glyph("Home", "M3 11 12 3.5 21 11 M5.5 10v9h5v-5h3v5h5v-9") }
    val HourglassTop by lazy { glyph("HourglassTop", "M6 4h12M6 20h12M7 4v3q0 2 5 5-5 3-5 5v3m10-16v3q0 2-5 5 5 3 5 5v3M8 8h8") }
    val Image by lazy { glyph("Image", "M4 5h16v14H4zm2 11 4-4 2 2 3-4 3 5M8 9h.01") }
    val Inbox by lazy { glyph("Inbox", "M4 13l3-8h10l3 8v6H4zm0 0h5l1.5 3h3l1.5-3h5") }
    val Info by lazy { glyph("Info", "M20 12a8 8 0 1 1-16 0 8 8 0 1 1 16 0z M12 11v5m0-8h.01") }
    val InsertDriveFile by lazy { glyph("InsertDriveFile", "M6 3h8l4 4v14H6zm8 0v5h4M9 15h6") }
    val Key by lazy { glyph("Key", "M11 8a4 4 0 1 1-8 0 4 4 0 1 1 8 0z m-1 3 9 9m-2-2 2-2m-5-1 2-2") }
    val KeyboardArrowDown by lazy { glyph("KeyboardArrowDown", "M6 9l6 6 6-6") }
    val KeyboardArrowRight by lazy { glyph("KeyboardArrowRight", "M10 6l6 6-6 6", mirror = true) }
    val KeyboardArrowUp by lazy { glyph("KeyboardArrowUp", "M6 15l6-6 6 6") }
    val Language by lazy { glyph("Language", "M4 6h10m-5-2v2m3 0q-1 6-7 8m1-5q2 4 6 5m1 5 4-8 4 8m-6-3h4") }
    val Layers by lazy { glyph("Layers", "M3 10l9-6 9 6-9 6zm1 5 8 5 8-5") }
    val LocalHospital by lazy { glyph("LocalHospital", "M5 4h14v16H5zm7 4v8m-4-4h8") }
    val LockReset by lazy { glyph("LockReset", "M7 11h10v9H7zm2 0V8a3 3 0 1 1 6 0m-3 7v2M18 6l2 2m0-4v4h-4") }
    val Login by lazy { glyph("Login", "M13 4h7v16h-7M4 12h11m-4-4 4 4-4 4", mirror = true) }
    val Logout by lazy { glyph("Logout", "M11 4H4v16h7m-2-8h11m-4-4 4 4-4 4", mirror = true) }
    val MeetingRoom by lazy { glyph("MeetingRoom", "M5 20h14M7 20V5l9-2v17M10 20V8h5m-2 6h.01") }
    val Menu by lazy { glyph("Menu", "M4 6h16M4 12h12M4 18h16") }
    val MenuBook by lazy { glyph("MenuBook", "M12 7q-4-4-8-2v13q5-2 8 2 3-4 8-2V5q-4-2-8 2v13m-6-8q1.8-.3 3 1m6 0 3-2") }
    val MilitaryTech by lazy { glyph("MilitaryTech", "M8 3h8l-1.5 5h-5z M17 14a5 5 0 1 1-10 0 5 5 0 1 1 10 0z M10 14l1.4 1.4 2.6-2.8m-4 5.2-1 3.2 3-1 3 1-1-3.2") }
    val MoreHoriz by lazy { glyph("MoreHoriz", "M5.5 12h.01m6.5 0h.01m6.5 0h.01", width = 3f) }
    val NightsStay by lazy { glyph("NightsStay", "M20 14q-5 2-8.5-2T11 4a8 8 0 1 0 9 10z") }
    val Notifications by lazy { glyph("Notifications", "M7 10a5 5 0 1 1 10 0v4l2 3H5l2-3zm3 9q2 3 4 0") }
    val NotificationsActive by lazy { glyph("NotificationsActive", "M7 10a5 5 0 1 1 10 0v4l2 3H5l2-3zm3 9q2 3 4 0M3 10l1-3m17 3-1-3") }
    val OpenInBrowser by lazy { glyph("OpenInBrowser", "M5 6h14v13H5zm0 4h14m-7 6 4-4m-3 0h3v3") }
    val OpenInFull by lazy { glyph("OpenInFull", "M4 9V4h5m6 0h5v5m0 6v5h-5m-6 0H4v-5") }
    val OpenInNew by lazy { glyph("OpenInNew", "M12 5H5v14h14v-7m-8 0 8-8m-5 0h5v5") }
    val Palette by lazy { glyph("Palette", "M20 12a8 8 0 1 0-8 8h1q2 0 1-2l-.5-1q-.5-1 1-1H17q3 0 3-4z M7.5 11h.01M10 7.5h.01m4.5.2h.01m2.5 3.3h.01") }
    val PeopleOutline by lazy { glyph("PeopleOutline", "M13 8a3 3 0 1 1-6 0 3 3 0 1 1 6 0z M4 19v-1q0-4 6-4t6 4v1m0-14a3 3 0 0 1 0 6m2 3q3 1 3 4v1") }
    val Person by lazy { glyph("Person", "M15 8a3 3 0 1 1-6 0 3 3 0 1 1 6 0z M5 19q0-5 7-5t7 5") }
    val PhotoCamera by lazy { glyph("PhotoCamera", "M4 7h4l1.5-3h5L16 7h4v13H4zm11 6a3 3 0 1 1-6 0 3 3 0 1 1 6 0z") }
    val PhotoLibrary by lazy { glyph("PhotoLibrary", "M6 5h14v13H6zm-3 4v12h13m-8-6 3-3 2 2 3-4 3 4m-9-6h.01") }
    val PictureAsPdf by lazy { glyph("PictureAsPdf", "M6 3h8l4 4v14H6zm8 0v5h4M8 17l4-6 2 5 2 1-5 .5z") }
    val PlayArrow by lazy { glyph("PlayArrow", "M8 5l11 7-11 7z") }
    val PlayCircle by lazy { glyph("PlayCircle", "M20 12a8 8 0 1 1-16 0 8 8 0 1 1 16 0z M10 8l6 4-6 4z") }
    val PriorityHigh by lazy { glyph("PriorityHigh", "M12 4v10m0 5h.01", width = 3f) }
    val Public by lazy { glyph("Public", "M20 12a8 8 0 1 1-16 0 8 8 0 1 1 16 0z M4 12h16m-8-8q-6 8 0 16m0-16q6 8 0 16") }
    val Quiz by lazy { glyph("Quiz", "M5 4h14v16H5zm5 6q0-2 2-2t2 2q0 1-2 2v1m0 3h.01") }
    val RadioButtonUnchecked by lazy { glyph("RadioButtonUnchecked", "M19 12a7 7 0 1 1-14 0 7 7 0 1 1 14 0z") }
    val Refresh by lazy { glyph("Refresh", "M19 10a7 7 0 1 0-1 7m1-12v5h-5") }
    val Remove by lazy { glyph("Remove", "M5 12h14") }
    val RestartAlt by lazy { glyph("RestartAlt", "M5 11a7 7 0 1 1 2 6M5 6v5h5") }
    val Restaurant by lazy { glyph("Restaurant", "M6 4v5q0 2 2 2t2-2V4M8 4v16m9-16q-3 2-3 9h3m0-9v16") }
    val Schedule by lazy { glyph("Schedule", "M20 12a8 8 0 1 1-16 0 8 8 0 1 1 16 0z M12 7v5l4 2") }
    val School by lazy { glyph("School", "M3 9l9-5 9 5-9 5zm4 3v4c3 3 7 3 10 0v-4m4-3v7") }
    val Search by lazy { glyph("Search", "M15.5 10a5.5 5.5 0 1 1-11 0 5.5 5.5 0 1 1 11 0z M14 14l5.5 5.5") }
    val Security by lazy { glyph("Security", "M12 3l7 3v6q0 5-7 9-7-4-7-9V6z m-3 9 2 2 4-4") }
    val Send by lazy { glyph("Send", "M4 4l17 8-17 8 3-8zm3 8h14", mirror = true) }
    val Settings by lazy { glyph("Settings", "M10 4h4l.7 2.6 2 .9 2.6-.8 2 3.4-1.8 1.9v2l1.8 1.9-2 3.4-2.6-.8-2 .9-.7 2.6h-4l-.7-2.6-2-.9-2.6.8-2-3.4L4.5 14v-2l-1.8-1.9 2-3.4 2.6.8 2-.9z M14.7 13a2.7 2.7 0 1 1-5.4 0 2.7 2.7 0 1 1 5.4 0z") }
    val Shield by lazy { glyph("Shield", "M12 3l7 3v6q0 5-7 9-7-4-7-9V6z") }
    val Slideshow by lazy { glyph("Slideshow", "M4 5h16v14H4zm6 3 5 4-5 4z") }
    val SmartToy by lazy { glyph("SmartToy", "M6 7h12q2 0 2 2v8q0 2-2 2H6q-2 0-2-2V9q0-2 2-2zm6 0V4m-4 8h.01m8 0h.01m-7 4h6m-11-4H2m18 0h2") }
    val Star by lazy { glyph("Star", "M12 3l2.5 5.8 6.3.7-4.7 4.3 1.3 6.2-5.4-3.1-5.4 3.1 1.3-6.2-4.7-4.3 6.3-.7z") }
    val Subject by lazy { glyph("Subject", "M4 5h16M4 10h11M4 15h16M4 20h8", mirror = true) }
    val Sync by lazy { glyph("Sync", "M5 9a7 7 0 0 1 12-3l2 2m0-4v4h-4m4 7a7 7 0 0 1-12 3l-2-2m0 4v-4h4") }
    val SystemUpdate by lazy { glyph("SystemUpdate", "M8 3h8q2 0 2 2v14q0 2-2 2H8q-2 0-2-2V5q0-2 2-2zm4 4v8m-3-3 3 3 3-3m-4 6h2") }
    val TableChart by lazy { glyph("TableChart", "M4 5h16v14H4zm0 5h16m-10 0v9m5-9v9") }
    val Timer by lazy { glyph("Timer", "M19 13a7 7 0 1 1-14 0 7 7 0 1 1 14 0z M10 3h4m-2 3V3m0 6v5l3-1m2-6 2-2") }
    val TouchApp by lazy { glyph("TouchApp", "M10 13V6a2 2 0 0 1 4 0v6l3 1q2 1 2 3l-1 4h-7l-5-5q-1-2 1-2l3 1M7 7a5 5 0 0 1 9-3") }
    val TrendingUp by lazy { glyph("TrendingUp", "M4 17l5-5 4 3 6-7m-5 0h5v5") }
    val Tune by lazy { glyph("Tune", "M4 6h16M4 12h16M4 18h16M9 4v4m6 2v4m-5 2v4") }
    val UnfoldMore by lazy { glyph("UnfoldMore", "M8 8l4-4 4 4m-8 8 4 4 4-4") }
    val Verified by lazy { glyph("Verified", "M12 3l2.3 1.6 2.8-.1 1.1 2.6 2.3 1.6-.7 2.7.7 2.7-2.3 1.6-1.1 2.6-2.8-.1L12 20l-2.3-1.6-2.8.1-1.1-2.6-2.3-1.6.7-2.7-.7-2.7 2.3-1.6 1.1-2.6 2.8.1z M8.5 11.5 11 14l4.7-4.6") }
    val Vibration by lazy { glyph("Vibration", "M8 5h8v14H8zm3 11h2M4 8l-2 4 2 4m16-8 2 4-2 4") }
    val ViewAgenda by lazy { glyph("ViewAgenda", "M4 5h16v6H4zm0 9h16v5H4z") }
    val Visibility by lazy { glyph("Visibility", "M3 12q4-5 9-5t9 5q-4 5-9 5t-9-5z M14.6 12a2.6 2.6 0 1 1-5.2 0 2.6 2.6 0 1 1 5.2 0z") }
    val VisibilityOff by lazy { glyph("VisibilityOff", "M3 12q2.5-3 5-4m3-1q6-.5 10 5-2 2.5-4.5 4m-3 1q-6 1-10-5M4 4l16 16") }
    val VpnLock by lazy { glyph("VpnLock", "M12 3l7 3v6q0 5-7 9-7-4-7-9V6z M9 11h6v5H9zm1 0V9a2 2 0 1 1 4 0v2") }
    val Warning by lazy { glyph("Warning", "M12 4 3 19h18z M12 9v4m0 3h.01") }
    val WbSunny by lazy { glyph("WbSunny", "M16 12a4 4 0 1 1-8 0 4 4 0 1 1 8 0z M12 3v2m0 14v2M3 12h2m14 0h2M6 6l1.5 1.5m9 9L18 18M6 18l1.5-1.5m9-9L18 6") }
    val Widgets by lazy { glyph("Widgets", "M4 4h6v6H4zm10 0 5 2-2 5-5-2zM4 14h6v6H4zm10 0h6v6h-6z") }
    val ZoomIn by lazy { glyph("ZoomIn", "M15 10a5 5 0 1 1-10 0 5 5 0 1 1 10 0z m-1 4 5 5m-9-12v6m-3-3h6") }
}

private fun glyph(name: String, outline: String, width: Float = 1.65f, mirror: Boolean = false): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirror)
        .addPath(
            pathData = PathParser().parsePathString(outline).toNodes(),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        )
        .build()
