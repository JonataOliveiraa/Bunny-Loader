package dev.bunnyloader.util

fun formatSize(bytes: Long): String = when {
    bytes < 0 -> "…"
    bytes >= 1024 * 1024 -> String.format("%.1f MB", bytes / 1024.0 / 1024.0)
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}

fun formatCount(n: Long): String = when {
    n < 1_000 -> "$n"
    n < 10_000 -> oneDecimal(n / 100) + "k"
    n < 1_000_000 -> "${n / 1_000}k"
    n < 10_000_000 -> oneDecimal(n / 100_000) + "M"
    else -> "${n / 1_000_000}M"
}

private fun oneDecimal(tenths: Long): String =
    if (tenths % 10 == 0L) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"

fun formatDate(iso: String): String {
    val parts = iso.split("-")
    if (parts.size != 3) return iso
    val months = listOf(
        "jan.", "fev.", "mar.", "abr.", "mai.", "jun.",
        "jul.", "ago.", "set.", "out.", "nov.", "dez.",
    )
    val m = parts[1].toIntOrNull()?.minus(1)?.coerceIn(0, 11) ?: return iso
    return "${parts[2].trimStart('0')} de ${months[m]} de ${parts[0]}"
}
