package com.zea.howwellsleep

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import com.zea.howwellsleep.data.Store
import com.zea.howwellsleep.ui.HowWellApp
import com.zea.howwellsleep.ui.Screen
import com.zea.howwellsleep.ui.theme.WellsleepTheme

class MainActivity : ComponentActivity() {

    private val notifPerm =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        Store.init(applicationContext)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            WellsleepTheme {
                HowWellApp(initialScreen = intentScreen())
            }
        }
    }

    /** 支持 am start --es screen TEXT 直接打开某个页面，方便测试与后续做桌面快捷方式 */
    private fun intentScreen(): Screen =
        intent?.getStringExtra("screen")
            ?.uppercase()
            ?.let { name -> Screen.entries.firstOrNull { it.name == name } }
            ?: Screen.HOME
}
