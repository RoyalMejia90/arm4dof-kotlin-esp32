package ec.edu.yachaytech.arm4dof

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import ec.edu.yachaytech.arm4dof.ui.AppRoot
import ec.edu.yachaytech.arm4dof.ui.ArmTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ArmTheme { AppRoot() }
        }
    }
}
