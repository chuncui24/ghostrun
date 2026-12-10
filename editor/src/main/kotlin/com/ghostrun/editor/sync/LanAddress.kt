package com.ghostrun.editor.sync

import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * 枚举本机可被手机访问的 IPv4 地址。
 *
 * 只做排序不做过滤：虚拟网卡（VMware / VirtualBox / WSL / vEthernet）在部分机器上是唯一
 * 能通的路径，直接排除会让用户「明明连着网却找不到地址」。排序规则：
 * 1. 私有网段（10/8、172.16/12、192.168/16）优先；
 * 2. 名字像虚拟网卡的往后排；
 * 3. 同档按接口名稳定排序，UI 每次展示顺序一致。
 */
object LanAddress {

    data class Local(val iface: String, val address: String)

    fun list(): List<Local> {
        val result = mutableListOf<Local>()
        val interfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull() ?: return emptyList()
        for (nif in interfaces) {
            val up = runCatching { nif.isUp }.getOrDefault(false)
            val loopback = runCatching { nif.isLoopback }.getOrDefault(true)
            if (!up || loopback) continue
            for (addr in runCatching { nif.inetAddresses.toList() }.getOrDefault(emptyList())) {
                if (addr !is Inet4Address) continue
                if (addr.isLoopbackAddress || addr.isLinkLocalAddress) continue
                val host = addr.hostAddress ?: continue
                result += Local(nif.name, host)
            }
        }
        return result.sortedWith(compareBy({ rank(it) }, { it.iface }, { it.address }))
    }

    fun preferred(): Local? = list().firstOrNull()

    private fun rank(local: Local): Int {
        var rank = if (isPrivate(local.address)) 0 else 10
        val name = local.iface.lowercase()
        if (VIRTUAL_HINTS.any { name.contains(it) }) rank += 5
        return rank
    }

    private fun isPrivate(ip: String): Boolean {
        val parts = ip.split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size != 4) return false
        return when (parts[0]) {
            10 -> true
            172 -> parts[1] in 16..31
            192 -> parts[1] == 168
            else -> false
        }
    }

    private val VIRTUAL_HINTS = listOf(
        "vmware",
        "virtualbox",
        "vbox",
        "vethernet",
        "wsl",
        "docker",
        "hyper-v",
        "tap",
        "tun",
        "loopback",
    )
}
