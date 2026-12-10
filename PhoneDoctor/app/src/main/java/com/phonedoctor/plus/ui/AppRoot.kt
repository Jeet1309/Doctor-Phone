package com.phonedoctor.plus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.phonedoctor.plus.core.Bg
import com.phonedoctor.plus.data.CheckupStore
import com.phonedoctor.plus.data.Session
import com.phonedoctor.plus.ui.auth.LoginScreen
import com.phonedoctor.plus.ui.checkup.CheckupScreen
import com.phonedoctor.plus.ui.home.HomeScreen
import com.phonedoctor.plus.ui.onboarding.OnboardingScreen
import com.phonedoctor.plus.ui.price.PriceScreen
import com.phonedoctor.plus.ui.report.ReportScreen

object Routes {
    const val LOGIN = "login"
    const val HOME = "home"
    const val CHECKUP = "checkup"
    const val PRICE = "price"
    const val REPORT = "report"
}

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val session by Session.flow(context).collectAsStateWithLifecycle(initialValue = null)
    CheckupStore.ensureLoaded(context)

    val state = session
    if (state == null) {
        Box(Modifier.fillMaxSize().background(Bg), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    if (!state.onboarded) {
        OnboardingScreen(onDone = { })
        return
    }

    val nav = rememberNavController()
    val start = if (state.signedIn) Routes.HOME else Routes.LOGIN

    NavHost(navController = nav, startDestination = start) {
        composable(Routes.LOGIN) {
            LoginScreen(
                initialServer = state.serverUrl,
                onSignedIn = {
                    nav.navigate(Routes.HOME) {
                        popUpTo(Routes.LOGIN) { inclusive = true }
                    }
                },
            )
        }
        composable(Routes.HOME) {
            HomeScreen(
                session = state,
                onOpenCheckup = { nav.navigate(Routes.CHECKUP) },
                onOpenPrice = { nav.navigate(Routes.PRICE) },
                onOpenReport = { nav.navigate(Routes.REPORT) },
                onSignedOut = {
                    nav.navigate(Routes.LOGIN) {
                        popUpTo(0) { inclusive = true }
                    }
                },
            )
        }
        composable(Routes.CHECKUP) {
            CheckupScreen(
                onHome = { nav.navigate(Routes.HOME) { popUpTo(Routes.HOME) { inclusive = true } } },
                onPrice = { nav.navigate(Routes.PRICE) },
                onReport = { nav.navigate(Routes.REPORT) },
            )
        }
        composable(Routes.PRICE) {
            PriceScreen(
                deviceModel = "",
                onHome = { nav.navigate(Routes.HOME) { popUpTo(Routes.HOME) { inclusive = true } } },
                onCheckup = { nav.navigate(Routes.CHECKUP) },
                onReport = { nav.navigate(Routes.REPORT) },
            )
        }
        composable(Routes.REPORT) {
            ReportScreen(
                phone = state.phone,
                onHome = { nav.navigate(Routes.HOME) { popUpTo(Routes.HOME) { inclusive = true } } },
                onCheckup = { nav.navigate(Routes.CHECKUP) },
                onPrice = { nav.navigate(Routes.PRICE) },
            )
        }
    }
}
