package com.example.mypersiandictyak

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.mypersiandictyak.ui.components.FrahangLoader
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.mypersiandictyak.data.SessionViewModel
import com.example.mypersiandictyak.data.StartScreen
import com.example.mypersiandictyak.nav.CodePurpose
import com.example.mypersiandictyak.nav.ConfirmCode
import com.example.mypersiandictyak.nav.ForgotPassword
import com.example.mypersiandictyak.nav.Main
import com.example.mypersiandictyak.nav.Onboarding
import com.example.mypersiandictyak.nav.ResetPassword
import com.example.mypersiandictyak.nav.ResetSuccess
import com.example.mypersiandictyak.nav.SignIn
import com.example.mypersiandictyak.nav.SignUp
import com.example.mypersiandictyak.screens.auth.ConfirmCodeScreen
import com.example.mypersiandictyak.screens.auth.ForgotPasswordScreen
import com.example.mypersiandictyak.screens.auth.OnboardingScreen
import com.example.mypersiandictyak.screens.auth.ResetPasswordScreen
import com.example.mypersiandictyak.screens.auth.ResetSuccessScreen
import com.example.mypersiandictyak.screens.auth.SignInScreen
import com.example.mypersiandictyak.screens.auth.SignUpScreen
import com.example.mypersiandictyak.screens.main.MainScreen
import com.example.mypersiandictyak.R
import com.example.mypersiandictyak.ui.theme.Fr
import com.example.mypersiandictyak.ui.theme.aurora
import com.example.mypersiandictyak.ui.theme.MyPersianDictYakTheme
import com.example.mypersiandictyak.ui.theme.isAppInDarkTheme

// AppCompatActivity — чтобы работала смена языка через AppCompatDelegate
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.example.mypersiandictyak.data.Captcha.attach(this)
        enableEdgeToEdge(darkBars, darkBars)
        setContent {
            MyPersianDictYakTheme {
                AppRoot()
            }
        }
    }
}

// Значки строки состояния следуют за темой приложения
private val darkBars = SystemBarStyle.dark(Color.TRANSPARENT)
private val lightBars = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)

@Composable
private fun SystemBarsStyle() {
    val activity = LocalContext.current as? ComponentActivity ?: return
    val dark = isAppInDarkTheme()
    LaunchedEffect(dark) {
        val style = if (dark) darkBars else lightBars
        activity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }
}

@Composable
private fun AppRoot(session: SessionViewModel = viewModel()) {
    val start by session.start.collectAsStateWithLifecycle()
    val signedIn by session.signedIn.collectAsStateWithLifecycle()
    val email by session.email.collectAsStateWithLifecycle()

    if (start == StartScreen.Loading) {
        // Пока Supabase восстанавливает вход и словарь копируется на телефон (при первом запуске это дольше)
        Box(Modifier.fillMaxSize().aurora(Fr.colors), contentAlignment = Alignment.Center) {
            FrahangLoader(size = 130.dp, text = stringResource(R.string.loading))
        }
        return
    }

    val nav = rememberNavController()
    SystemBarsStyle()
    val goMain: () -> Unit = {
        session.markOnboardingSeen()
        nav.navigate(Main) {
            popUpTo(nav.graph.id) { inclusive = true }
            launchSingleTop = true
        }
    }
    // Закрыть (✕) любой экран авторизации: вернуться в приложение, если оно уже открыто под ним
    val close: () -> Unit = {
        if (!nav.popBackStack(Main, inclusive = false)) goMain()
    }

    NavHost(
        navController = nav,
        startDestination = if (start == StartScreen.Main) Main else Onboarding
    ) {
        composable<Onboarding> {
            OnboardingScreen(
                onClose = goMain,
                onSignIn = { nav.navigate(SignIn) },
                onSignUp = { nav.navigate(SignUp) }
            )
        }
        composable<SignIn> {
            SignInScreen(
                onBack = { nav.popBackStack() },
                onClose = close,
                onSignedIn = goMain,
                onSignUp = { nav.navigate(SignUp) { popUpTo<SignIn> { inclusive = true } } },
                onForgotPassword = { nav.navigate(ForgotPassword) }
            )
        }
        composable<SignUp> {
            SignUpScreen(
                onBack = { nav.popBackStack() },
                onClose = close,
                onCodeSent = { nav.navigate(ConfirmCode(it, CodePurpose.SIGN_UP)) },
                onSignedIn = goMain,
                onSignIn = { nav.navigate(SignIn) { popUpTo<SignUp> { inclusive = true } } }
            )
        }
        composable<ConfirmCode> { entry ->
            val args = entry.toRoute<ConfirmCode>()
            ConfirmCodeScreen(
                email = args.email,
                purpose = args.purpose,
                onBack = { nav.popBackStack() },
                onClose = close,
                onConfirmed = {
                    when (args.purpose) {
                        CodePurpose.SIGN_UP -> goMain()
                        CodePurpose.RESET_PASSWORD -> nav.navigate(ResetPassword(fromProfile = false)) {
                            popUpTo<ForgotPassword> { inclusive = true }
                        }
                    }
                }
            )
        }
        composable<ForgotPassword> {
            ForgotPasswordScreen(
                onBack = { nav.popBackStack() },
                onClose = close,
                onCodeSent = { nav.navigate(ConfirmCode(it, CodePurpose.RESET_PASSWORD)) }
            )
        }
        composable<ResetPassword> { entry ->
            val args = entry.toRoute<ResetPassword>()
            ResetPasswordScreen(
                onBack = { nav.popBackStack() },
                onClose = close,
                onDone = {
                    nav.navigate(ResetSuccess(args.fromProfile)) { popUpTo<ResetPassword> { inclusive = true } }
                }
            )
        }
        composable<ResetSuccess> { entry ->
            val args = entry.toRoute<ResetSuccess>()
            ResetSuccessScreen(
                fromProfile = args.fromProfile,
                onBack = close,
                onClose = close,
                onContinue = close
            )
        }
        composable<Main> {
            MainScreen(
                isSignedIn = signedIn,
                email = email,
                onSignIn = { nav.navigate(SignIn) },
                onSignUp = { nav.navigate(SignUp) },
                onChangePassword = { nav.navigate(ResetPassword(fromProfile = true)) },
                onSignOut = session::signOut
            )
        }
    }
}
