package ec.edu.yachaytech.arm4dof

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import ec.edu.yachaytech.arm4dof.ui.AppRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF4DB6AC),
                    secondary = Color(0xFF80CBC4),
                    tertiary = Color(0xFFFFB74D),
                    background = Color(0xFF101414),
                    surface = Color(0xFF101414),
                ),
            ) {
                AppRoot()
            }
        }
    }
}
