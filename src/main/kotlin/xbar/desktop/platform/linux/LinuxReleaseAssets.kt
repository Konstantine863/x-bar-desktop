package xbar.desktop.platform.linux

import xbar.desktop.platform.AssetKind
import xbar.desktop.platform.InstallKind
import xbar.desktop.platform.ReleaseAsset

/**
 * Выбор ассета обновления Linux: deb для deb-установки, portable tar.gz для PORTABLE
 * (data-model.md, ReleaseAsset). Ссылка — только HTTPS.
 */
class LinuxReleaseAssets {
    fun choose(installKind: InstallKind, assets: List<ReleaseAsset>): ReleaseAsset? {
        val kind = when (installKind) {
            InstallKind.LINUX_DEB -> AssetKind.LINUX_DEB
            else -> AssetKind.LINUX_TAR_GZ
        }
        val candidates = assets.filter { it.kind == kind && it.url.startsWith("https://") }
        val suffix = when (kind) {
            AssetKind.LINUX_DEB -> ".deb"
            AssetKind.LINUX_TAR_GZ -> ".tar.gz"
            else -> null
        }
        return candidates.firstOrNull { suffix != null && it.name.endsWith(suffix) }
            ?: candidates.firstOrNull()
    }
}
