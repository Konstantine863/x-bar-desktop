package xbar.desktop.cli

import java.io.PrintStream

/** Разобранная подкоманда x-bar cli. */
internal sealed interface CliCommand {
    data object Help : CliCommand
    data class Add(val url: String) : CliCommand
    data object ListServers : CliCommand
    data class Connect(val target: String) : CliCommand
    /** Неизвестная команда или лишние аргументы: справка в stderr, exit 1. */
    data object Invalid : CliCommand
}

/** Разбор argv без зависимостей: контракт интерфейса жёстко зафиксирован. */
internal object CliArgs {
    fun parse(args: List<String>): CliCommand = when (args.firstOrNull()) {
        null -> CliCommand.Help
        "help" -> if (args.size == 1) CliCommand.Help else CliCommand.Invalid
        "add" -> if (args.size == 2) CliCommand.Add(args[1]) else CliCommand.Invalid
        "list" -> if (args.size == 1) CliCommand.ListServers else CliCommand.Invalid
        "connect" -> if (args.size == 2) CliCommand.Connect(args[1]) else CliCommand.Invalid
        else -> CliCommand.Invalid
    }
}

internal fun printHelp(out: PrintStream) {
    out.println("x-bar cli — консольный режим X-BAR (только Linux)")
    out.println()
    out.println("  x-bar cli add <url>           загрузить подписку и сохранить узлы")
    out.println("  x-bar cli list                показать провайдеров и серверы")
    out.println("  x-bar cli connect <номер|имя> подключиться и держать туннель до Ctrl+C")
    out.println("  x-bar cli help                эта справка")
}
