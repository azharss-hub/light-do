
package app.lightdo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val store = Store(applicationContext)

        val appTypography = Typography().let { default ->
            Typography(
                displayLarge = default.displayLarge.copy(fontFamily = AppFont),
                displayMedium = default.displayMedium.copy(fontFamily = AppFont),
                displaySmall = default.displaySmall.copy(fontFamily = AppFont),

                headlineLarge = default.headlineLarge.copy(fontFamily = AppFont),
                headlineMedium = default.headlineMedium.copy(fontFamily = AppFont),
                headlineSmall = default.headlineSmall.copy(fontFamily = AppFont),

                titleLarge = default.titleLarge.copy(fontFamily = AppFont),
                titleMedium = default.titleMedium.copy(fontFamily = AppFont),
                titleSmall = default.titleSmall.copy(fontFamily = AppFont),

                bodyLarge = default.bodyLarge.copy(fontFamily = AppFont),
                bodyMedium = default.bodyMedium.copy(fontFamily = AppFont),
                bodySmall = default.bodySmall.copy(fontFamily = AppFont),

                labelLarge = default.labelLarge.copy(fontFamily = AppFont),
                labelMedium = default.labelMedium.copy(fontFamily = AppFont),
                labelSmall = default.labelSmall.copy(fontFamily = AppFont)
            )
        }

        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Blue,
                    background = Background,
                    surface = Card
                ),
                typography = appTypography
            ) {
                LightDoApp(store)
            }
        }
    }
}
