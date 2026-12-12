package xbar.desktop.ui

/** Тексты интерфейса. Строки переносятся дословно из Android strings.xml. */
object Strings {
    const val appName = "X-BAR"
    const val connect = "Подключить"
    const val disconnect = "Отключить"
    const val connecting = "Подключение…"
    const val connected = "Подключено"
    const val disconnected = "Отключено"
    const val error = "Ошибка"
    const val chooseServer = "Выберите сервер"
    const val noProviders = "Нет провайдеров. Добавьте подписку."
    const val addProvider = "Добавить провайдера"
    const val noServers = "Нет серверов"
    const val pingServers = "Пинг серверов"
    const val notAvailable = "н/д"
    const val save = "Сохранить"
    const val cancel = "Отмена"
    const val close = "Закрыть"
    const val delete = "Удалить"
    const val refresh = "Обновить"
    const val settings = "Настройки"
    const val back = "Назад"
    const val subscriptionUrl = "Ссылка подписки"
    const val subscriptionSaved = "Подписка сохранена"
    const val invalidLink = "Некорректная ссылка"
    const val updateSubscriptionNow = "Обновление подписки…"
    const val updateButton = "Обновить"
    const val nodes = "Узлы"
    const val manually = "Вручную"
    const val connectionConfig = "Конфиг подключения"
    const val copy = "Копировать"
    const val share = "Поделиться"
    const val hideUrl = "Запрещено подпиской"
    const val noGroups = "В подписке нет групп"
    const val updatedJustNow = "обновлено только что"

    /** Заголовок о сборке: ОС берём из Platform, чтобы Linux не назывался Windows (T018). */
    fun appForPlatform(osLabel: String): String = "X-BAR для " + osLabel
}
