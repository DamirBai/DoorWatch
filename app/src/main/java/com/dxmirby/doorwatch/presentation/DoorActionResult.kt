package com.dxmirby.doorwatch.presentation

data class DoorActionResult(
    val success: Boolean,
    val message: String,
    val code: Int,
    val debug: String = ""
)