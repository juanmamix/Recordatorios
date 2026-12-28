package com.juanmamix.recordatorios

import android.view.View

/** Filas agrupadas en tarjetas, como las listas de iOS. */
fun View.groupedBackground(first: Boolean, last: Boolean) {
    setBackgroundResource(
        when {
            first && last -> R.drawable.row_single
            first -> R.drawable.row_top
            last -> R.drawable.row_bottom
            else -> R.drawable.row_middle
        }
    )
}
