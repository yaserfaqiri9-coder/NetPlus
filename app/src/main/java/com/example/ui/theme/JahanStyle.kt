package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Shared by the storefront, sign-in forms, account operations and the manager panel. */
object JahanStyle {
    val Sky = Brush.verticalGradient(
        0f to Color(0xff63b7ff), .52f to Color(0xff258eea), 1f to Color(0xff1988eb)
    )
    val ControlShape = RoundedCornerShape(ArianaSpacing.ButtonRadius)
    val CardShape = RoundedCornerShape(ArianaSpacing.CardRadius)
    val SheetShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    val DialogShape = RoundedCornerShape(18.dp)
    val CardElevation = 4.dp
    val RailTint = Color(0xffd8ecff)

    @Composable
    fun fieldColors() = OutlinedTextFieldDefaults.colors(
        unfocusedContainerColor = ArianaColors.SurfaceSubtle,
        focusedContainerColor = ArianaColors.Surface,
        unfocusedBorderColor = ArianaColors.Border,
        focusedBorderColor = ArianaColors.PrimaryBlue,
        focusedLabelColor = ArianaColors.PrimaryBlue,
        unfocusedLabelColor = ArianaColors.TextSecondary,
        errorBorderColor = ArianaColors.Error
    )
}
