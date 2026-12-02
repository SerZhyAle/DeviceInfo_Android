package com.sza.deviceinfo.wear.ui.theme

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Typography

private val BASE_TYPOGRAPHY = Typography()

/**
 * The watch's type scale (ported from FMS_A S3257): the Wear Material one, with `display1` sized at
 * 48 sp / 52 sp ExtraBold while leaving `display2`, `display3`, and all other tokens at their library defaults.
 */
val WearAppTypography: Typography = BASE_TYPOGRAPHY.copy(
    display1 = BASE_TYPOGRAPHY.display1.copy(
        fontSize = 48.sp,
        lineHeight = 52.sp,
        fontWeight = FontWeight.ExtraBold
    )
)
