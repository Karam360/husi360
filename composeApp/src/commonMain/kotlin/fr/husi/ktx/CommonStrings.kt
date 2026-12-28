package fr.husi.ktx

fun String?.emptyAsNull(): String? = this?.takeIf { it.isNotEmpty() }
fun String?.blankAsNull(): String? = this?.takeIf { it.isNotBlank() }

/** Keeps "15 GB" in this order inside text that runs from right to left. */
fun String.isolateLeftToRight(): String = "\u2066$this\u2069"
