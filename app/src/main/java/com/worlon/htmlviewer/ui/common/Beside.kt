package com.worlon.htmlviewer.ui.common

/**
 * How an open file stands beside the list on a wide screen.
 * [showList] brings a folded list back, and is null while the list is there.
 * [isNarrow] leaves room for fewer buttons in the bar, as on a foldable.
 */
class Beside(val showList: (() -> Unit)?, val isNarrow: Boolean)
