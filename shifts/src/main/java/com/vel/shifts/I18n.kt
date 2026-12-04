package com.vel.shifts

/** Тексты на четырёх языках. Язык меняется в настройках, без перезапуска. */
object I18n {
    val languages = listOf("ru" to "Русский", "uk" to "Українська", "pl" to "Polski", "en" to "English")

    private val ru = mapOf(
        "month_total" to "Отработано за месяц",
        "rate" to "Стоимость часа",
        "earned" to "Заработок за месяц",
        "enter" to "Сколько отработано",
        "hint" to "Например 10.45 = 10 ч 45 мин",
        "save" to "Сохранить",
        "delete" to "Удалить",
        "cancel" to "Отмена",
        "settings" to "Настройки",
        "language" to "Язык",
        "background" to "Фон",
        "choose" to "Выбрать картинку",
        "remove" to "Убрать",
        "currency" to "Валюта",
        "invalid" to "Формат: часы.минуты, минут меньше 60",
        "week" to "неделя",
        "close" to "Закрыть",
        "days" to "Рабочих дней",
        "today" to "Сегодня",
    )
    private val uk = mapOf(
        "month_total" to "Відпрацьовано за місяць",
        "rate" to "Вартість години",
        "earned" to "Заробіток за місяць",
        "enter" to "Скільки відпрацьовано",
        "hint" to "Наприклад 10.45 = 10 год 45 хв",
        "save" to "Зберегти",
        "delete" to "Видалити",
        "cancel" to "Скасувати",
        "settings" to "Налаштування",
        "language" to "Мова",
        "background" to "Фон",
        "choose" to "Вибрати картинку",
        "remove" to "Прибрати",
        "currency" to "Валюта",
        "invalid" to "Формат: години.хвилини, хвилин менше 60",
        "week" to "тиждень",
        "close" to "Закрити",
        "days" to "Робочих днів",
        "today" to "Сьогодні",
    )
    private val pl = mapOf(
        "month_total" to "Przepracowano w miesiącu",
        "rate" to "Stawka za godzinę",
        "earned" to "Zarobek w miesiącu",
        "enter" to "Ile przepracowano",
        "hint" to "Np. 10.45 = 10 godz. 45 min",
        "save" to "Zapisz",
        "delete" to "Usuń",
        "cancel" to "Anuluj",
        "settings" to "Ustawienia",
        "language" to "Język",
        "background" to "Tło",
        "choose" to "Wybierz obraz",
        "remove" to "Usuń tło",
        "currency" to "Waluta",
        "invalid" to "Format: godziny.minuty, minut mniej niż 60",
        "week" to "tydzień",
        "close" to "Zamknij",
        "days" to "Dni pracy",
        "today" to "Dziś",
    )
    private val en = mapOf(
        "month_total" to "Worked this month",
        "rate" to "Hourly rate",
        "earned" to "Earned this month",
        "enter" to "Hours worked",
        "hint" to "E.g. 10.45 = 10 h 45 min",
        "save" to "Save",
        "delete" to "Delete",
        "cancel" to "Cancel",
        "settings" to "Settings",
        "language" to "Language",
        "background" to "Background",
        "choose" to "Choose picture",
        "remove" to "Remove",
        "currency" to "Currency",
        "invalid" to "Format: hours.minutes, minutes under 60",
        "week" to "week",
        "close" to "Close",
        "days" to "Work days",
        "today" to "Today",
    )

    fun t(lang: String, key: String): String =
        (when (lang) { "uk" -> uk; "pl" -> pl; "en" -> en; else -> ru })[key] ?: ru[key] ?: key
}
