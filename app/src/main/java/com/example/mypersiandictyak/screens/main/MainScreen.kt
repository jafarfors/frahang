package com.example.mypersiandictyak.screens.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.mypersiandictyak.data.SearchViewModel
import androidx.compose.runtime.collectAsState
import androidx.navigation.toRoute
import com.example.mypersiandictyak.data.RolesRepository
import com.example.mypersiandictyak.nav.FeaturedTab
import com.example.mypersiandictyak.nav.SentHistory
import com.example.mypersiandictyak.nav.Notifications
import com.example.mypersiandictyak.nav.Proposal
import com.example.mypersiandictyak.nav.ReportWord
import com.example.mypersiandictyak.nav.RoleRequest
import com.example.mypersiandictyak.screens.roles.SentHistoryScreen
import com.example.mypersiandictyak.data.SupabaseProvider
import com.example.mypersiandictyak.data.Features
import io.github.jan.supabase.auth.auth
import com.example.mypersiandictyak.screens.roles.NotificationsScreen
import com.example.mypersiandictyak.screens.roles.ProposalScreen
import com.example.mypersiandictyak.screens.roles.ReportScreen
import com.example.mypersiandictyak.screens.roles.RoleRequestScreen
import com.example.mypersiandictyak.nav.ProfileTab
import com.example.mypersiandictyak.nav.RatingBoard
import com.example.mypersiandictyak.nav.TaskGame
import com.example.mypersiandictyak.nav.Tasks
import com.example.mypersiandictyak.nav.WritingGuide
import com.example.mypersiandictyak.screens.tasks.RatingScreen
import com.example.mypersiandictyak.screens.tasks.TaskGameScreen
import com.example.mypersiandictyak.screens.tasks.TasksScreen
import com.example.mypersiandictyak.screens.tasks.WritingGuideScreen
import com.example.mypersiandictyak.nav.SearchTab
import com.example.mypersiandictyak.nav.SettingsTab
import com.example.mypersiandictyak.nav.WordDetail
import com.example.mypersiandictyak.ui.components.PillBottomBar
import com.example.mypersiandictyak.ui.components.Tab
import com.example.mypersiandictyak.ui.theme.Fr
import com.example.mypersiandictyak.ui.theme.aurora
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

// Контейнер с нижним меню. Меню висит поверх контента, как "таблетка" в макете.
@Composable
fun MainScreen(
    isSignedIn: Boolean,
    email: String?,
    onSignIn: () -> Unit,
    onSignUp: () -> Unit,
    onChangePassword: () -> Unit,
    onSignOut: () -> Unit,
) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val dest = backStack?.destination
    val selected = when {
        dest == null -> Tab.Search
        dest.hasRoute(SearchTab::class) -> Tab.Search
        dest.hasRoute(FeaturedTab::class) -> Tab.Featured
        dest.hasRoute(ProfileTab::class) -> Tab.Profile
        dest.hasRoute(SettingsTab::class) -> Tab.Settings
        else -> null // карточка слова
    }
    // Одна ViewModel поиска на весь контейнер: запрос и результаты не теряются при переходах
    val searchVm: SearchViewModel = viewModel()

    val roleStatus by RolesRepository.status.collectAsState()
    // Отправлять может только суперадмин: гость сначала входит, обычный пользователь подаёт заявку на роль
    val contribute: (() -> Unit) -> Unit = { go ->
        when {
            SupabaseProvider.client.auth.currentUserOrNull() == null -> onSignIn()
            roleStatus?.role?.canPropose == true -> go()
            else -> nav.navigate(RoleRequest)
        }
    }
    val hazeState = rememberHazeState()
    val colors = Fr.colors

    Box(Modifier.fillMaxSize().aurora(colors)) {
        // Источник размытия для меню: всё, что прокручивается под ним
        NavHost(navController = nav, startDestination = SearchTab, modifier = Modifier.fillMaxSize().hazeSource(hazeState)) {
            composable<SearchTab> {
                SearchScreen(
                    searchVm,
                    onWordClick = { nav.navigate(WordDetail(it)) },
                    onAddWord = { contribute { nav.navigate(Proposal()) } },
                    onTasks = { nav.navigate(Tasks) },
                    onRating = { nav.navigate(RatingBoard) },
                    onGuide = { nav.navigate(WritingGuide) }
                )
            }
            composable<WordDetail> {
                WordDetailScreen(
                    onBack = { nav.popBackStack() },
                    // Крестик закрывает всё и возвращает на чистый поиск, стрелка назад возвращает к результатам
                    onClose = { searchVm.clear(); nav.selectTab(Tab.Search) },
                    onNeedLogin = onSignIn,
                    onReport = { nav.navigate(ReportWord(it)) },
                    onPropose = { nav.navigate(Proposal(it)) },
                    onRoleRequest = { nav.navigate(RoleRequest) }
                )
            }
            composable<ReportWord> { ReportScreen(it.toRoute<ReportWord>().id, onBack = { nav.popBackStack() }, onRoleRequest = { nav.navigate(RoleRequest) }) }
            composable<Proposal> { entry ->
                val id = entry.toRoute<Proposal>().id
                ProposalScreen(
                    wordId = id.takeIf { it >= 0 },
                    onBack = { nav.popBackStack() },
                    onOpenWord = { nav.navigate(WordDetail(it)) },
                    onGuide = { nav.navigate(WritingGuide) },
                    onSignIn = onSignIn,
                    onRoleRequest = { nav.navigate(RoleRequest) }
                )
            }
            composable<WritingGuide> { WritingGuideScreen(onBack = { nav.popBackStack() }) }
            composable<Tasks> {
                TasksScreen(
                    onBack = { nav.popBackStack() },
                    onCheckGame = { contribute { nav.navigate(TaskGame(addEnglish = false)) } },
                    onEnglishGame = { contribute { nav.navigate(TaskGame(addEnglish = true)) } },
                    onAddWord = { contribute { nav.navigate(Proposal()) } },
                    onRating = { nav.navigate(RatingBoard) },
                    onSignIn = onSignIn
                )
            }
            composable<TaskGame> { entry ->
                TaskGameScreen(
                    addEnglish = entry.toRoute<TaskGame>().addEnglish,
                    onBack = { nav.popBackStack() },
                    onReport = { nav.navigate(ReportWord(it)) },
                    onSignIn = onSignIn
                )
            }
            composable<RatingBoard> { RatingScreen(onBack = { nav.popBackStack() }, onSignIn = onSignIn) }
            composable<RoleRequest> { RoleRequestScreen(onBack = { nav.popBackStack() }) }
            composable<SentHistory> { SentHistoryScreen(onBack = { nav.popBackStack() }, onOpenWord = { nav.navigate(WordDetail(it)) }) }
            composable<Notifications> { NotificationsScreen(onBack = { nav.popBackStack() }) }
            composable<FeaturedTab> {
                FeaturedScreen(
                    isSignedIn = isSignedIn || !Features.accounts,
                    onWordClick = { nav.navigate(WordDetail(it)) },
                    onSignIn = onSignIn,
                    onSignUp = onSignUp
                )
            }
            composable<ProfileTab> {
                ProfileScreen(
                    isSignedIn = isSignedIn,
                    onBack = { nav.selectTab(Tab.Search) },
                    onClose = { nav.selectTab(Tab.Search) },
                    onChangePassword = onChangePassword,
                    onFeatured = { nav.selectTab(Tab.Featured) },
                    onSignIn = onSignIn,
                    onSignUp = onSignUp,
                    onNotifications = { nav.navigate(Notifications) },
                    onRoleRequest = { nav.navigate(RoleRequest) },
                    onTasks = { nav.navigate(Tasks) },
                    onRating = { nav.navigate(RatingBoard) },
                    onGuide = { nav.navigate(WritingGuide) },
                    onSent = { nav.navigate(SentHistory) }
                )
            }
            composable<SettingsTab> {
                SettingsScreen(isSignedIn = isSignedIn, email = email, onSignIn = onSignIn, onSignOut = onSignOut)
            }
        }

        PillBottomBar(
            selected = selected,
            onSelect = { nav.selectTab(it) },
            hazeState = hazeState,
            badge = if ((roleStatus?.unread ?: 0) > 0) Tab.Profile else null,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

private fun NavHostController.selectTab(tab: Tab) {
    // Поиск лежит в начале стека. Если сохранять и восстанавливать его состояние, вместе с ним вернётся
    // и открытая поверх него карточка слова, поэтому просто снимаем всё, что выше
    if (tab == Tab.Search && popBackStack(SearchTab, inclusive = false)) return
    val route: Any = when (tab) {
        Tab.Search -> SearchTab
        Tab.Featured -> FeaturedTab
        Tab.Profile -> ProfileTab
        Tab.Settings -> SettingsTab
    }
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
