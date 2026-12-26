package com.vlad.basedspendingtracker

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.vlad.basedspendingtracker.data.database.AppDatabase
import com.vlad.basedspendingtracker.data.repository.SpendingRepository
import com.vlad.basedspendingtracker.ui.screens.AddExpenseScreen
import com.vlad.basedspendingtracker.ui.screens.DashboardScreen
import com.vlad.basedspendingtracker.ui.theme.BasedSpendingTrackerTheme
import com.vlad.basedspendingtracker.viewmodel.MainViewModel
import com.vlad.basedspendingtracker.viewmodel.MainViewModelFactory
import com.vlad.basedspendingtracker.ui.screens.RecurringExpensesScreen
import com.vlad.basedspendingtracker.ui.screens.AddRecurringExpenseScreen
import com.vlad.basedspendingtracker.ui.screens.SettingsScreen
import com.vlad.basedspendingtracker.ui.screens.ManageCategoriesScreen
import com.vlad.basedspendingtracker.ui.screens.AddCategoryScreen
import com.vlad.basedspendingtracker.data.entity.Expense
import androidx.compose.material3.AlertDialog
import kotlinx.coroutines.launch
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import com.vlad.basedspendingtracker.ui.screens.EditExpenseScreen
import com.vlad.basedspendingtracker.ui.screens.OnboardingScreen
import java.util.*
import androidx.compose.ui.platform.LocalContext
import com.vlad.basedspendingtracker.ui.screens.StatisticsScreen
import android.widget.Toast
import androidx.navigation.NavHostController
import com.vlad.basedspendingtracker.data.auth.AuthManager
import com.vlad.basedspendingtracker.data.household.Household
import com.vlad.basedspendingtracker.data.household.HouseholdRepository
import com.vlad.basedspendingtracker.data.household.InviteLinks
import com.vlad.basedspendingtracker.data.billing.BillingManager
import com.vlad.basedspendingtracker.ui.screens.household.PlusScreen
import com.vlad.basedspendingtracker.ui.screens.household.HouseholdSettleUpScreen
import com.vlad.basedspendingtracker.ui.screens.household.HouseholdAddCategoryScreen
import com.vlad.basedspendingtracker.ui.screens.household.HouseholdAddRecurringScreen
import com.vlad.basedspendingtracker.ui.screens.household.HouseholdCategoriesScreen
import com.vlad.basedspendingtracker.ui.screens.household.HouseholdDashboardScreen
import com.vlad.basedspendingtracker.ui.screens.household.HouseholdEntryScreen
import com.vlad.basedspendingtracker.ui.screens.household.HouseholdExpenseFormScreen
import com.vlad.basedspendingtracker.ui.screens.household.HouseholdRecurringScreen
import com.vlad.basedspendingtracker.ui.screens.household.HouseholdSettingsScreen
import com.vlad.basedspendingtracker.ui.screens.household.HouseholdStatisticsScreen
import com.vlad.basedspendingtracker.viewmodel.HouseholdUiState
import com.vlad.basedspendingtracker.viewmodel.HouseholdViewModel
import com.vlad.basedspendingtracker.viewmodel.HouseholdViewModelFactory
import com.vlad.basedspendingtracker.ui.formatMoney
import com.vlad.basedspendingtracker.ui.components.DollarCurrencyCheck
import com.vlad.basedspendingtracker.util.CurrentMonth
import com.vlad.basedspendingtracker.data.NetworkStatus
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.vlad.basedspendingtracker.data.rates.CurrencyCodes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier

class MainActivity : AppCompatActivity() {

    // Opened from an invite link while the app was already running (launchMode singleTop)
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleInviteLink(intent)
    }

    private fun handleInviteLink(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        InviteLinks.parse(intent.data)?.let { InviteLinks.pending.value = it }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Initialize database and repository
        val database = AppDatabase.getDatabase(this)
        val repository = SpendingRepository(
            categoryDao = database.categoryDao(),
            expenseDao = database.expenseDao(),
            budgetDao = database.budgetDao(),
            recurringExpenseDao = database.recurringExpenseDao()
        )

        // Opened from an invite link (cold start)
        handleInviteLink(intent)

        setContent {
            BasedSpendingTrackerTheme {
                AppNavigation(
                    repository = repository
                )
            }
        }
    }
}

@Composable
fun AppNavigation(
    repository: SpendingRepository,
    viewModel: MainViewModel = run {
        val appContext = LocalContext.current.applicationContext
        viewModel(
            factory = MainViewModelFactory(repository) {
                // Runs after each finished write, so the widget never shows stale totals
                BudgetWidgetProvider.updateAllWidgets(appContext)
            }
        )
    }
) {
    val context = LocalContext.current

    // Group feature. Firebase is only touched once the user signs in from the group screen.
    val householdViewModel: HouseholdViewModel = viewModel(
        factory = remember {
            HouseholdViewModelFactory(
                HouseholdRepository(),
                AuthManager(context.applicationContext),
                BillingManager(context.applicationContext),
                NetworkStatus(context.applicationContext)
            )
        }
    )

    // One place to surface group errors (bad invite code, no connection, etc.),
    // always as translated text
    val resources = LocalResources.current
    val householdError by householdViewModel.error.collectAsState()
    LaunchedEffect(householdError) {
        householdError?.let {
            Toast.makeText(context, resources.getString(it.id, *it.args.toTypedArray()), Toast.LENGTH_LONG).show()
            householdViewModel.clearError()
        }
    }

    // Initialize default categories
    LaunchedEffect(Unit) {
        viewModel.initializeDefaultCategories()
    }

    // A personal save that failed (instead of crashing)
    LaunchedEffect(Unit) {
        viewModel.errors.collect { text ->
            Toast.makeText(context, resources.getString(text), Toast.LENGTH_LONG).show()
        }
    }

    // Every time the app comes to the front (including the first time): Android can
    // keep it alive for days, so a new day's recurring payments and a new month's
    // budget must not wait for a restart. Cheap when nothing changed.
    val resumeScope = rememberCoroutineScope()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        CurrentMonth.refresh()
        resumeScope.launch { viewModel.checkAndResetBudgetIfNewMonth(context) }
        householdViewModel.refreshMaintenance()
    }

    val budget by viewModel.currentMonthBudget.collectAsState(initial = null)

    // null = still loading from the database. Deciding on a loading value would
    // flash the onboarding screen for a moment on every launch.
    val budgetCount by viewModel.budgetCount.collectAsState(initial = null)

    if (budgetCount == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        )
    } else if (budgetCount == 0) {
        // No budget has ever been created: first launch.
        // (A new month briefly has no budget of its own; that's not a first launch,
        // so this checks "any budget ever" rather than "a budget for this month".)
        OnboardingScreen(
            onComplete = {
                val calendar = Calendar.getInstance()
                val locale = Locale.getDefault()
                val currency = try {
                    Currency.getInstance(locale)
                } catch (_: Exception) {
                    Currency.getInstance("USD")
                }

                viewModel.setInitialBudget(
                    monthlyLimit = 0.0,
                    currentMonth = calendar.get(Calendar.MONTH) + 1,
                    currentYear = calendar.get(Calendar.YEAR),
                    // Not currency.symbol: for the Mexican peso, Canadian dollar and
                    // others that's a plain "$", which would later convert as US dollars
                    currencySymbol = CurrencyCodes.storageSymbolFor(currency.currencyCode)
                )
            }
        )
    } else {
        // Main app navigation
        val navController = rememberNavController()

        // An invite link was opened: go to the group list, which offers to join.
        // (Waits here, past onboarding, so a first launch from a link still works.)
        val pendingInvite by InviteLinks.pending.collectAsState()
        LaunchedEffect(pendingInvite) {
            if (pendingInvite != null) {
                navController.navigate("household") { launchSingleTop = true }
            }
        }

        // Any group screen can ask for the CSpend Plus screen (free group used up,
        // a locked group's banner, the plan row in the group list)
        LaunchedEffect(Unit) {
            householdViewModel.paywallEvents.collect {
                navController.navigate("household_plus") { launchSingleTop = true }
            }
        }

        // Purchase results from Google Play, as short messages
        LaunchedEffect(Unit) {
            householdViewModel.notices.collect { notice ->
                val text = when (notice) {
                    HouseholdViewModel.Notice.PURCHASE_PENDING -> R.string.plus_notice_pending
                    HouseholdViewModel.Notice.PURCHASE_FAILED -> R.string.plus_notice_failed
                    HouseholdViewModel.Notice.PLUS_ACTIVE -> R.string.plus_notice_active
                    HouseholdViewModel.Notice.OTHER_ACCOUNT -> R.string.plus_notice_other_account
                    HouseholdViewModel.Notice.NOTHING_TO_RESTORE -> R.string.plus_notice_nothing_to_restore
                    HouseholdViewModel.Notice.ACCOUNT_DELETED -> R.string.account_deleted_notice
                    HouseholdViewModel.Notice.WRONG_ACCOUNT_CHOSEN -> R.string.delete_account_wrong_account
                    HouseholdViewModel.Notice.GUEST_IN_USE -> R.string.guest_in_use
                    HouseholdViewModel.Notice.TOO_MANY_JOIN_ATTEMPTS -> R.string.join_too_many_attempts
                    HouseholdViewModel.Notice.NEEDS_CONNECTION -> R.string.needs_connection
                }
                Toast.makeText(context, resources.getString(text), Toast.LENGTH_LONG).show()
            }
        }

        // Budgets saved as a plain "$" by older versions: ask once which dollar it is
        DollarCurrencyCheck(
            budgetSymbol = budget?.currencySymbol,
            onChoose = { symbol -> viewModel.updateCurrency(symbol) }
        )

        NavHost(
            navController = navController,
            startDestination = "dashboard"
        ) {
            composable("dashboard") {
                // Deleting is instant, with Undo in a snackbar instead of an "Are you sure?" dialog
                val snackbarHostState = remember { SnackbarHostState() }
                val scope = rememberCoroutineScope()
                val deletedText = stringResource(R.string.expense_deleted)
                val undoText = stringResource(R.string.undo_button)

                DashboardScreen(
                    viewModel = viewModel,
                    snackbarHostState = snackbarHostState,
                    onAddExpenseClick = {
                        navController.navigate("add_expense")
                    },
                    onSettingsClick = {
                        navController.navigate("settings")
                    },
                    onRecurringClick = {
                        navController.navigate("recurring_expenses")
                    },
                    onCategoriesClick = {
                        navController.navigate("manage_categories")
                    },
                    onExpenseEdit = { expense ->
                        navController.navigate("edit_expense/${expense.id}")
                    },
                    onExpenseDelete = { expense ->
                        viewModel.deleteExpense(expense)
                        scope.launch {
                            snackbarHostState.currentSnackbarData?.dismiss()
                            val result = snackbarHostState.showSnackbar(
                                message = deletedText,
                                actionLabel = undoText,
                                duration = SnackbarDuration.Short
                            )
                            if (result == SnackbarResult.ActionPerformed) viewModel.restoreExpense(expense)
                        }
                    },
                    onStatisticsClick = { month, year ->
                        navController.navigate("statistics/$month/$year")
                    },
                    onHouseholdClick = {
                        navController.navigate("household")
                    }
                )
            }

            composable("settings") {
                SettingsScreen(
                    viewModel = viewModel,
                    onNavigateBack = {
                        navController.popBackStack()
                    },
                    onShowTutorial = {
                        navController.navigate("onboarding")
                    },
                    onBudgetUpdated = {
                        navController.navigate("dashboard") {
                            popUpTo("dashboard") { inclusive = true }
                        }
                    }
                )
            }

            composable("onboarding") {
                OnboardingScreen(
                    onComplete = {
                        navController.popBackStack()
                    }
                )
            }

            composable("manage_categories") {
                ManageCategoriesScreen(
                    viewModel = viewModel,
                    onNavigateBack = {
                        navController.popBackStack()
                    },
                    onAddCategoryClick = {
                        navController.navigate("add_category")
                    }
                )
            }

            composable("add_category") {
                AddCategoryScreen(
                    viewModel = viewModel,
                    onNavigateBack = {
                        navController.popBackStack()
                    }
                )
            }

            composable("add_expense") {
                AddExpenseScreen(
                    viewModel = viewModel,
                    onNavigateBack = {
                        navController.popBackStack()
                    }
                )
            }

            composable("edit_expense/{expenseId}") { backStackEntry ->
                val expenseId = backStackEntry.arguments?.getString("expenseId")?.toIntOrNull()

                if (expenseId != null) {
                    EditExpenseScreen(
                        viewModel = viewModel,
                        expenseId = expenseId,
                        onNavigateBack = {
                            navController.popBackStack()
                        }
                    )
                }
            }

            composable("recurring_expenses") {
                RecurringExpensesScreen(
                    viewModel = viewModel,
                    onNavigateBack = {
                        navController.popBackStack()
                    },
                    onAddRecurringClick = {
                        navController.navigate("add_recurring_expense")
                    }
                )
            }

            composable("add_recurring_expense") {
                AddRecurringExpenseScreen(
                    viewModel = viewModel,
                    onNavigateBack = {
                        navController.popBackStack()
                    }
                )
            }

            composable("statistics/{month}/{year}") { backStackEntry ->
                val now = Calendar.getInstance()
                val month = backStackEntry.arguments?.getString("month")?.toIntOrNull()
                    ?: (now.get(Calendar.MONTH) + 1)
                val year = backStackEntry.arguments?.getString("year")?.toIntOrNull()
                    ?: now.get(Calendar.YEAR)

                StatisticsScreen(
                    viewModel = viewModel,
                    month = month,
                    year = year,
                    onNavigateBack = {
                        navController.popBackStack()
                    }
                )
            }

            // ---------------------------------------------------------------
            // Group spending
            // ---------------------------------------------------------------

            // The list of the user's groups (or sign-in)
            composable("household") {
                val state by householdViewModel.uiState.collectAsState()
                HouseholdEntryScreen(
                    viewModel = householdViewModel,
                    uiState = state,
                    defaultCurrency = budget?.currencySymbol ?: "$",
                    onNavigateBack = { navController.popBackStack() },
                    onOpenGroup = { id ->
                        navController.navigate("household_group/$id") { launchSingleTop = true }
                    }
                )
            }

            // One group's dashboard. The ID is in the route so Android can restore
            // the right group after it kills the app in the background.
            composable("household_group/{householdId}") { backStackEntry ->
                val householdId = backStackEntry.arguments?.getString("householdId")
                // Select during composition, not in an effect, so RequireHousehold
                // already sees the selection on this first frame (once per ID)
                remember(householdId) {
                    householdId?.let { householdViewModel.selectHousehold(it) }
                    householdId
                }
                RequireHousehold(householdViewModel, navController) { household ->
                    HouseholdDashboardScreen(
                        viewModel = householdViewModel,
                        household = household,
                        onNavigateBack = { navController.popBackStack() },
                        onAddExpenseClick = { navController.navigate("household_add_expense") },
                        onEditExpense = { navController.navigate("household_edit_expense/${it.id}") },
                        onSettingsClick = { navController.navigate("household_settings") },
                        onRecurringClick = { navController.navigate("household_recurring") },
                        onCategoriesClick = { navController.navigate("household_categories") },
                        onStatisticsClick = { month, year ->
                            navController.navigate("household_statistics/$month/$year")
                        },
                        onSettleUpClick = { month, year ->
                            navController.navigate("household_settle/$month/$year")
                        }
                    )
                }
            }

            composable("household_plus") {
                PlusScreen(
                    viewModel = householdViewModel,
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            // month = year = 0 settles a whole trip
            composable("household_settle/{month}/{year}") { backStackEntry ->
                val month = backStackEntry.arguments?.getString("month")?.toIntOrNull() ?: 0
                val year = backStackEntry.arguments?.getString("year")?.toIntOrNull() ?: 0
                RequireHousehold(householdViewModel, navController) { household ->
                    HouseholdSettleUpScreen(
                        viewModel = householdViewModel,
                        household = household,
                        month = month,
                        year = year,
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
            }

            composable("household_add_expense") {
                RequireHousehold(householdViewModel, navController) {
                    HouseholdExpenseFormScreen(
                        viewModel = householdViewModel,
                        expenseId = null,
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
            }

            composable("household_edit_expense/{expenseId}") { backStackEntry ->
                val expenseId = backStackEntry.arguments?.getString("expenseId")
                RequireHousehold(householdViewModel, navController) {
                    if (expenseId != null) {
                        HouseholdExpenseFormScreen(
                            viewModel = householdViewModel,
                            expenseId = expenseId,
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }
                }
            }

            composable("household_categories") {
                RequireHousehold(householdViewModel, navController) {
                    HouseholdCategoriesScreen(
                        viewModel = householdViewModel,
                        onNavigateBack = { navController.popBackStack() },
                        onAddCategoryClick = { navController.navigate("household_add_category") }
                    )
                }
            }

            composable("household_add_category") {
                RequireHousehold(householdViewModel, navController) {
                    HouseholdAddCategoryScreen(
                        viewModel = householdViewModel,
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
            }

            composable("household_recurring") {
                RequireHousehold(householdViewModel, navController) {
                    HouseholdRecurringScreen(
                        viewModel = householdViewModel,
                        onNavigateBack = { navController.popBackStack() },
                        onAddRecurringClick = { navController.navigate("household_add_recurring") }
                    )
                }
            }

            composable("household_add_recurring") {
                RequireHousehold(householdViewModel, navController) {
                    HouseholdAddRecurringScreen(
                        viewModel = householdViewModel,
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
            }

            composable("household_settings") {
                RequireHousehold(householdViewModel, navController) { household ->
                    HouseholdSettingsScreen(
                        viewModel = householdViewModel,
                        household = household,
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
            }

            composable("household_statistics/{month}/{year}") { backStackEntry ->
                val cal = Calendar.getInstance()
                val month = backStackEntry.arguments?.getString("month")?.toIntOrNull()
                    ?: (cal.get(Calendar.MONTH) + 1)
                val year = backStackEntry.arguments?.getString("year")?.toIntOrNull()
                    ?: cal.get(Calendar.YEAR)
                RequireHousehold(householdViewModel, navController) {
                    HouseholdStatisticsScreen(
                        viewModel = householdViewModel,
                        month = month,
                        year = year,
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
            }
        }
    }
}

/**
 * Shows [content] for the open group. If the group goes away (the user left it,
 * it was deleted, or they signed out), jumps back to the group list.
 *
 * Worked out here from the list and the selection directly, rather than from a
 * derived flow, so a group selected this frame is never mistaken for a missing one.
 */
@Composable
private fun RequireHousehold(
    viewModel: HouseholdViewModel,
    navController: NavHostController,
    content: @Composable (Household) -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val selectedId by viewModel.selectedHouseholdId.collectAsState()
    val current = (state as? HouseholdUiState.Ready)?.groups?.find { it.id == selectedId }

    when {
        current != null -> content(current)
        state == HouseholdUiState.Loading -> Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) { CircularProgressIndicator() }
        else -> LaunchedEffect(Unit) {
            navController.popBackStack("household", inclusive = false)
        }
    }
}
