package xbar.desktop.cli

import kotlinx.coroutines.runBlocking
import xbar.desktop.core.SubscriptionManager
import xbar.desktop.core.toProvider
import xbar.desktop.data.InstanceLock
import xbar.desktop.data.Paths
import xbar.desktop.data.Profile
import xbar.desktop.data.Profiles
import xbar.desktop.model.Server
import xbar.desktop.model.SettingsMerge
import xbar.desktop.platform.OsFamily
import xbar.desktop.platform.Platforms
import java.io.PrintStream
import java.util.UUID

internal const val CLI_ONLY_LINUX = "CLI доступен только в Linux"
internal const val CLI_ALREADY_RUNNING = "X-BAR уже запущен; закройте GUI и повторите"

/** Узел с глобальным номером из вывода list: по нему же ищет connect. */
internal data class NumberedServer(val number: Int, val server: Server)

/** Сквозная нумерация по провайдерам: порядок list и connect обязан совпадать. */
internal fun numberedServers(profile: Profile): List<NumberedServer> {
    val known = profile.providers.map { it.id }.toSet()
    val ordered = buildList {
        profile.providers.forEach { provider ->
            addAll(profile.servers.filter { it.providerId == provider.id })
        }
        // Ручные серверы (providerId пустой) и осиротевшие узлы — после провайдерских.
        addAll(profile.servers.filter { it.providerId !in known })
    }
    return ordered.mapIndexed { index, server -> NumberedServer(index + 1, server) }
}

/**
 * Headless-режим Linux: без Compose, окна, трея и AppModel.
 * run() возвращает код выхода, чтобы Main мог вызвать exitProcess, а тесты — проверить результат.
 */
class XbarCli(
    private val out: PrintStream = System.out,
    private val err: PrintStream = System.err,
) {

    fun run(args: List<String>): Int {
        if (Platforms.current.os != OsFamily.LINUX) {
            err.println(CLI_ONLY_LINUX)
            return 1
        }
        return when (val command = CliArgs.parse(args)) {
            CliCommand.Help -> {
                printHelp(out)
                0
            }
            CliCommand.Invalid -> {
                printHelp(err)
                1
            }
            is CliCommand.Add -> add(command.url)
            CliCommand.ListServers -> list()
            is CliCommand.Connect -> connectServer(command.target, out, err)
        }
    }

    private fun add(rawUrl: String): Int {
        val link = rawUrl.trim()
        if (link.isEmpty()) {
            err.println("Укажите ссылку подписки: x-bar cli add <url>")
            return 1
        }
        Paths.ensureDirs()
        // GUI держит профиль в памяти: без блокировки его сохранение перезапишет наши узлы.
        if (!InstanceLock.acquire()) {
            err.println(CLI_ALREADY_RUNNING)
            return 1
        }
        return try {
            val (loaded, metadata) = runBlocking { SubscriptionManager().parseSubscription(link) }
            if (loaded.isEmpty()) {
                err.println("В подписке нет групп")
                return 1
            }
            val id = UUID.randomUUID().toString().take(8)
            val provider = metadata.toProvider(link, null).copy(id = id)
            val servers = loaded.map { it.copy(providerId = id) }
            val previous = Profiles.load(Paths.settingsFile)
            val profile = previous.copy(
                providers = previous.providers + provider,
                servers = previous.servers + servers,
                selectedProvider = id,
                settings = SettingsMerge.applySubscriptionSettings(previous.settings, provider).sanitized(),
            )
            // saveMerging, а не save: неизвестные ключи прежнего файла должны выжить.
            Profiles.saveMerging(profile, Paths.settingsFile)
            out.println("Провайдер: " + provider.title.ifBlank { "—" } + ", узлов: " + servers.size)
            0
        } catch (e: Exception) {
            err.println(e.message ?: "Не удалось загрузить подписку")
            1
        } finally {
            InstanceLock.release()
        }
    }

    private fun list(): Int {
        // Чтение без InstanceLock: GUI может быть запущен.
        val profile = Profiles.load(Paths.settingsFile)
        val numbered = numberedServers(profile)
        if (numbered.isEmpty()) {
            out.println("Серверов нет.")
            return 0
        }
        out.println("Провайдеры: " + profile.providers.size + ", узлов: " + numbered.size)
        profile.providers.forEachIndexed { index, provider ->
            val nodes = numbered.filter { it.server.providerId == provider.id }
            out.println(
                (index + 1).toString() + ". " + provider.title.ifBlank { "—" } +
                    " — " + nodes.size + " " + nodesWord(nodes.size)
            )
            nodes.forEach { printNode(out, it) }
        }
        val known = profile.providers.map { it.id }.toSet()
        val orphans = numbered.filter { it.server.providerId !in known }
        if (orphans.isNotEmpty()) {
            out.println("Без провайдера — " + orphans.size + " " + nodesWord(orphans.size))
            orphans.forEach { printNode(out, it) }
        }
        return 0
    }

    private fun printNode(out: PrintStream, node: NumberedServer) {
        val server = node.server
        out.println(
            "   [" + node.number + "] " +
                server.group.ifBlank { "—" } + " · " +
                server.name.ifBlank { "—" } + " · " +
                server.protocol.name + " · " +
                server.address.ifBlank { "—" } + ":" + server.port
        )
    }

    private fun nodesWord(count: Int): String {
        val mod100 = count % 100
        val mod10 = count % 10
        return when {
            mod100 in 11..14 -> "узлов"
            mod10 == 1 -> "узел"
            mod10 in 2..4 -> "узла"
            else -> "узлов"
        }
    }
}
