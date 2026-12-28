package com.taplus.enhance.model

/** 唤醒传送门时抓到的控件树节点：弹窗列表里可以复制文字、单独导出图片。 */
data class LayoutNode(
    val path: String,
    val depth: Int,
    val type: String,
    val size: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val hasText: Boolean,
    val hasImage: Boolean,
    val text: String,
    val hasAnimation: Boolean = false,
)
