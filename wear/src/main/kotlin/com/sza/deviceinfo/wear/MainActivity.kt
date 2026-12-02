package com.sza.deviceinfo.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import com.sza.deviceinfo.wear.ui.apps.systeminfo.SystemInfoScreen
import com.sza.deviceinfo.wear.ui.common.LocalWearInterfaceScale
import com.sza.deviceinfo.wear.ui.common.LocalWearRotaryFocusStack
import com.sza.deviceinfo.wear.ui.common.WearInterfaceScaleScope
import com.sza.deviceinfo.wear.ui.common.WearInterfaceScaleStore
import com.sza.deviceinfo.wear.ui.common.WearRotaryFocusStack
import com.sza.deviceinfo.wear.ui.theme.DeviceInfoWearTheme
import com.sza.deviceinfo.wear.ui.theme.LocalWearColorScheme
import com.sza.deviceinfo.wear.ui.theme.WearColorSchemeStore
import dagger.hilt.android.AndroidEntryPoint
import timber.log.Timber
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var interfaceScale: WearInterfaceScaleStore
    @Inject lateinit var colorScheme: WearColorSchemeStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Timber.d("DEVINF-0005: MainActivity created")
        setContent {
            // S0023, exception E1: one interface scale around the whole screen (UI-SIZING 1.2 section 2).
            val rotaryFocus = remember { WearRotaryFocusStack() }
            CompositionLocalProvider(
                LocalWearInterfaceScale provides interfaceScale,
                LocalWearColorScheme provides colorScheme,
                LocalWearRotaryFocusStack provides rotaryFocus
            ) {
                WearInterfaceScaleScope(interfaceScale.percent) {
                    DeviceInfoWearTheme(scheme = colorScheme.scheme) {
                        SystemInfoScreen()
                    }
                }
            }
        }
    }
}
