package com.neerly.mobile.core.util

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * The number in "%s km": one decimal, no trailing zero ("2", "1.5"), and "<0.1" for a shop
 * next door — it read "0.0 km" on Home and "0 km away" on the shop's ring.
 */
fun kmNumber(km: BigDecimal): String =
    if (km < BigDecimal("0.1")) "<0.1"
    else km.setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

fun kmNumber(km: Double): String = kmNumber(BigDecimal.valueOf(km))
