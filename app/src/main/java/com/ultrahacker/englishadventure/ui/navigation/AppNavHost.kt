package com.ultrahacker.englishadventure.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.ultrahacker.englishadventure.ui.screens.earnstars.EarnStarsScreen
import com.ultrahacker.englishadventure.ui.screens.daily.DailyChallengeScreen
import com.ultrahacker.englishadventure.ui.screens.games.GamesHubScreen
import com.ultrahacker.englishadventure.ui.screens.games.GrammarBattleGame
import com.ultrahacker.englishadventure.ui.screens.games.SentenceBuilderGame
import com.ultrahacker.englishadventure.ui.screens.games.WordCatcherGame
import com.ultrahacker.englishadventure.ui.screens.home.HomeScreen
import com.ultrahacker.englishadventure.ui.screens.leaderboard.LeaderboardScreen
import com.ultrahacker.englishadventure.ui.screens.leaderboard.LeagueScreen
import com.ultrahacker.englishadventure.ui.screens.lesson.LessonScreen
import com.ultrahacker.englishadventure.ui.screens.login.LoginScreen
import com.ultrahacker.englishadventure.ui.screens.map.AdventureMapScreen
import com.ultrahacker.englishadventure.ui.screens.nointernet.NoInternetScreen
import com.ultrahacker.englishadventure.ui.screens.parent.ParentDashboardScreen
import com.ultrahacker.englishadventure.ui.screens.profile.ProfileScreen
import com.ultrahacker.englishadventure.ui.screens.profile.AchievementsScreen
import com.ultrahacker.englishadventure.ui.screens.profile.StatsScreen
import com.ultrahacker.englishadventure.ui.screens.profilesetup.ProfileSetupScreen
import com.ultrahacker.englishadventure.ui.screens.quiz.KEY_REWARD_RESULT
import com.ultrahacker.englishadventure.ui.screens.quiz.KEY_SCORE_PCT
import com.ultrahacker.englishadventure.ui.screens.quiz.QuizScreen
import com.ultrahacker.englishadventure.ui.screens.revision.MyMistakesScreen
import com.ultrahacker.englishadventure.ui.screens.revision.RevisionPracticeScreen
import com.ultrahacker.englishadventure.ui.screens.revision.RevisionScreen
import com.ultrahacker.englishadventure.ui.screens.settings.SettingsScreen
import com.ultrahacker.englishadventure.ui.screens.shop.InventoryScreen
import com.ultrahacker.englishadventure.ui.screens.shop.ShopScreen
import com.ultrahacker.englishadventure.ui.screens.stories.StoriesListScreen
import com.ultrahacker.englishadventure.ui.screens.stories.StoryReaderScreen
import com.ultrahacker.englishadventure.ui.screens.result.ResultScreen
import com.ultrahacker.englishadventure.ui.screens.splash.SplashScreen
import com.ultrahacker.englishadventure.ui.screens.vocab.VocabularyScreen
import com.ultrahacker.englishadventure.ui.screens.world.WorldScreen

/**
 * Root navigation graph — fully wired.
 *
 * Core gameplay flow (splash -> login -> onboarding -> home -> map -> world ->
 * lesson -> quiz -> result) plus every feature hub: games, stories, vocab,
 * daily challenge, leaderboard/league, profile cluster, revision cluster,
 * shop/inventory and settings/parent zone.
 */
@Composable
fun AppNavHost(navController: NavHostController) {
    NavHost(
        navController = navController,
        startDestination = Routes.SPLASH,
    ) {
        // ---- Splash decides the entry destination --------------------------
        composable(Routes.SPLASH) {
            SplashScreen(onDestination = { destination ->
                val route = when (destination) {
                    is com.ultrahacker.englishadventure.ui.screens.splash.SplashDestination.Login -> Routes.LOGIN
                    is com.ultrahacker.englishadventure.ui.screens.splash.SplashDestination.NoInternet -> Routes.NO_INTERNET
                    is com.ultrahacker.englishadventure.ui.screens.splash.SplashDestination.Home -> Routes.HOME
                    // Profile doc missing for signed-in user → force onboarding
                    is com.ultrahacker.englishadventure.ui.screens.splash.SplashDestination.ProfileSetup -> Routes.PROFILE_SETUP
                }
                navController.navigate(route) {
                    popUpTo(Routes.SPLASH) { inclusive = true }
                }
            })
        }

        // ---- auth ------------------------------------------------------------
        composable(Routes.LOGIN) {
            LoginScreen(onAuthed = { isNewUser ->
                if (isNewUser) {
                    navController.navigate(Routes.PROFILE_SETUP) {
                        popUpTo(Routes.LOGIN) { inclusive = true }
                    }
                } else {
                    navController.navigate(Routes.HOME) {
                        popUpTo(Routes.LOGIN) { inclusive = true }
                    }
                }
            })
        }

        composable(Routes.NO_INTERNET) {
            NoInternetScreen(onBackToSplash = {
                navController.navigate(Routes.SPLASH) {
                    popUpTo(Routes.NO_INTERNET) { inclusive = true }
                }
            })
        }

        // ---- onboarding --------------------------------------------------------
        composable(Routes.PROFILE_SETUP) {
            ProfileSetupScreen(onSaved = {
                navController.navigate(Routes.HOME) {
                    popUpTo(0) { inclusive = true } // fresh stack after onboarding
                }
            })
        }

        // Shared: signed-out exit used by Profile + Settings.
        val onSignedOut: () -> Unit = {
            navController.navigate(Routes.SPLASH) {
                popUpTo(0) { inclusive = true }
            }
        }

        // ---- main hubs ---------------------------------------------------------
        composable(Routes.HOME) {
            HomeScreen(
                onStartLesson = { lessonId ->
                    navController.navigate(Routes.lesson(lessonId))
                },
                onNavigate = { route ->
                    navController.navigate(route) { launchSingleTop = true }
                },
                onOpenTab = { route ->
                    navController.navigate(route) { launchSingleTop = true }
                },
            )
        }

        composable(Routes.MAP) {
            AdventureMapScreen(
                onOpenWorld = { worldId ->
                    navController.navigate(Routes.world(worldId))
                },
                onBack = { navController.popBackStack() },
            )
        }

        // ---- gameplay ------------------------------------------------------------
        composable(
            route = Routes.WORLD,
            arguments = listOf(navArgument(Routes.ARG_WORLD_ID) { type = NavType.StringType }),
        ) { entry ->
            val worldId = entry.arguments?.getString(Routes.ARG_WORLD_ID).orEmpty()
            WorldScreen(
                worldId = worldId,
                onOpenLesson = { lessonId ->
                    navController.navigate(Routes.lesson(lessonId))
                },
                onBack = { navController.popBackStack() },
            )
        }

        composable(
            route = Routes.LESSON,
            arguments = listOf(navArgument(Routes.ARG_LESSON_ID) { type = NavType.StringType }),
        ) { entry ->
            val lessonId = entry.arguments?.getString(Routes.ARG_LESSON_ID).orEmpty()
            LessonScreen(
                lessonId = lessonId,
                onStartQuiz = { sessionId ->
                    // sessionId is already a full route built by Routes.quiz().
                    navController.navigate(sessionId)
                },
                onBack = { navController.popBackStack() },
            )
        }

        composable(
            route = Routes.QUIZ,
            arguments = listOf(navArgument(Routes.ARG_SESSION_ID) { type = NavType.StringType }),
        ) { entry ->
            val sessionId = entry.arguments?.getString(Routes.ARG_SESSION_ID).orEmpty()
            QuizScreen(
                sessionId = sessionId,
                onFinish = { rewardJson, scorePct ->
                    // Result sits directly above the lesson; back returns there.
                    navController.navigate("result/$sessionId") {
                        popUpTo(Routes.LESSON) { inclusive = true }
                    }
                    // Hand-off: the popped LESSON entry would lose its saved
                    // state, so the payload rides on the fresh RESULT entry.
                    navController.currentBackStackEntry?.savedStateHandle?.apply {
                        if (rewardJson != null) {
                            set(KEY_REWARD_RESULT, rewardJson)
                        }
                        set(KEY_SCORE_PCT, scorePct)
                    }
                },
                onExit = { navController.popBackStack() },
            )
        }

        composable(
            route = Routes.RESULT,
            arguments = listOf(navArgument(Routes.ARG_SESSION_ID) { type = NavType.StringType }),
        ) { entry ->
            val sessionId = entry.arguments?.getString(Routes.ARG_SESSION_ID).orEmpty()
            ResultScreen(
                sessionId = sessionId,
                handoffSavedState = entry.savedStateHandle,
                onNextLevel = { nextLessonId ->
                    navController.navigate(Routes.lesson(nextLessonId)) {
                        popUpTo(Routes.RESULT) { inclusive = true }
                    }
                },
                onPlayAgain = { quizSessionId ->
                    navController.navigate("quiz/$quizSessionId") {
                        popUpTo(Routes.RESULT) { inclusive = true }
                    }
                },
                onPracticeMistakes = {
                    navController.navigate(Routes.MY_MISTAKES)
                },
                onGoMap = {
                    navController.navigate(Routes.MAP) {
                        popUpTo(Routes.HOME)
                    }
                },
            )
        }

        // ---- games -----------------------------------------------------------------
        composable(Routes.GAMES_HUB) {
            GamesHubScreen(
                onBack = { navController.popBackStack() },
                onOpenGame = { route ->
                    navController.navigate(route) { launchSingleTop = true }
                },
            )
        }

        composable(Routes.GAME_WORD_CATCHER) {
            WordCatcherGame(onExit = { navController.popBackStack() })
        }

        composable(Routes.GAME_SENTENCE_BUILDER) {
            SentenceBuilderGame(onExit = { navController.popBackStack() })
        }

        composable(Routes.GAME_GRAMMAR_BATTLE) {
            GrammarBattleGame(onExit = { navController.popBackStack() })
        }

        // ---- stories -------------------------------------------------------------------
        composable(Routes.STORIES) {
            StoriesListScreen(
                onBack = { navController.popBackStack() },
                onOpenStory = { storyId ->
                    navController.navigate(Routes.storyReader(storyId))
                },
            )
        }

        composable(
            route = Routes.STORY_READER,
            arguments = listOf(navArgument(Routes.ARG_STORY_ID) { type = NavType.StringType }),
        ) { entry ->
            val storyId = entry.arguments?.getString(Routes.ARG_STORY_ID).orEmpty()
            StoryReaderScreen(
                storyId = storyId,
                onBack = { navController.popBackStack() },
            )
        }

        // ---- vocabulary / daily challenge -----------------------------------------------
        composable(Routes.VOCABULARY) {
            VocabularyScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.DAILY_CHALLENGE) {
            DailyChallengeScreen(onBack = { navController.popBackStack() })
        }

        // ---- social ---------------------------------------------------------------------
        composable(Routes.LEADERBOARD) {
            LeaderboardScreen(onBack = { navController.popBackStack() })
        }

        // LEAGUE stays a working standalone route (thin wrapper over the tab content).
        composable(Routes.LEAGUE) {
            LeagueScreen(onBack = { navController.popBackStack() })
        }

        // ---- profile cluster --------------------------------------------------------------
        composable(Routes.PROFILE) {
            ProfileScreen(
                onNavigate = { route ->
                    navController.navigate(route) { launchSingleTop = true }
                },
                onSignedOut = onSignedOut,
            )
        }

        composable(Routes.STATS) {
            StatsScreen(
                onBack = { navController.popBackStack() },
                onNavigate = { route ->
                    navController.navigate(route) { launchSingleTop = true }
                },
            )
        }

        composable(Routes.ACHIEVEMENTS) {
            AchievementsScreen(onBack = { navController.popBackStack() })
        }

        // ---- revision cluster ----------------------------------------------------------------
        composable(Routes.REVISION) {
            RevisionScreen(
                onBack = { navController.popBackStack() },
                onStartPractice = {
                    navController.navigate(Routes.REV_PRACTICE) { launchSingleTop = true }
                },
                onSeeMistakes = {
                    navController.navigate(Routes.MY_MISTAKES) { launchSingleTop = true }
                },
            )
        }

        composable(Routes.REV_PRACTICE) {
            RevisionPracticeScreen(onExit = { navController.popBackStack() })
        }

        composable(Routes.MY_MISTAKES) {
            MyMistakesScreen(
                onBack = { navController.popBackStack() },
                onNavigate = { route ->
                    navController.navigate(route) { launchSingleTop = true }
                },
            )
        }

        // ---- economy ---------------------------------------------------------------------------
        composable(Routes.EARN_STARS) {
            EarnStarsScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.SHOP) {
            ShopScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.INVENTORY) {
            InventoryScreen(
                onBack = { navController.popBackStack() },
                onGoShop = {
                    navController.navigate(Routes.SHOP) { launchSingleTop = true }
                },
            )
        }

        // ---- system -----------------------------------------------------------------------------
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onNavigate = { route ->
                    navController.navigate(route) { launchSingleTop = true }
                },
                onSignedOut = onSignedOut,
            )
        }

        composable(Routes.PARENT_DASHBOARD) {
            ParentDashboardScreen(
                onBack = { navController.popBackStack() },
                onAccountDeleted = onSignedOut,
            )
        }
    }
}
