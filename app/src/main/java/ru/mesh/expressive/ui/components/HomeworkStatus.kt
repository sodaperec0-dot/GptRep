package ru.mesh.expressive.ui.components

import ru.mesh.expressive.data.model.HomeworkItem
import ru.mesh.expressive.data.model.HomeworkSync

internal fun HomeworkSync.label() = when (this) {
    HomeworkSync.SENDING -> "Синхронизация…"
    HomeworkSync.UNCONFIRMED -> "Сервер не подтвердил отметку"
    HomeworkSync.CONFIRMED -> "Отметка синхронизирована"
    HomeworkSync.LOCAL -> "Личная отметка на устройстве"
}

internal fun HomeworkItem.completionAction() = when (pendingCompletion) {
    true -> "Повторить отметку о выполнении"
    false -> "Повторить снятие отметки"
    null -> if (isDone) "Вернуть в невыполненные" else "Отметить выполненным"
}
