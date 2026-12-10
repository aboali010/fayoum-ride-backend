package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.PersonPinCircle
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PersonPinCircle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.FirestoreRideRepository
import com.example.data.DriverLocationService
import com.example.data.GoogleAuthHelper
import com.example.ui.FayoumViewModel
import com.example.ui.FsUiState
import com.example.ui.MainTab
import com.example.ui.screens.AdminScreen
import com.example.ui.screens.DriverScreen
import com.example.ui.screens.GoogleSignInScreen
import com.example.ui.screens.RiderScreen
import com.example.ui.screens.GoogleProfileSetupScreen
import com.example.ui.screens.DeleteAccountButton
import com.example.ui.stringsFor
import com.example.ui.theme.FayoumRideTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.messaging.FirebaseMessaging
import androidx.compose.runtime.LaunchedEffect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import android.os.Build
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installAppCheck()
        enableEdgeToEdge()
        setContent {
            FayoumRideTheme {
                AppNavigation()
            }
        }
    }
}

/**
 * App Check: Play Integrity in release, debug provider in debug builds
 * (loaded reflectively so the debug artifact is not needed in release).
 * Enforcement is a Firebase Console switch: do NOT enforce until Play
 * Integrity is registered and debug tokens are allow-listed, otherwise
 * legitimate builds are locked out. Crashlytics initializes itself via
 * its library provider once google-services.json is present.
 */
private fun installAppCheck() {
    try {
        val factory = if (BuildConfig.DEBUG) {
            val debugFactoryClass = Class.forName(
                "com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory"
            )
            val instance = debugFactoryClass.getMethod("getInstance").invoke(null)
            instance as com.google.firebase.appcheck.AppCheckProviderFactory
        } else {
            PlayIntegrityAppCheckProviderFactory.getInstance()
        }
        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(factory)
    } catch (_: Exception) {
        // Placeholder CI config has no App Check registration; never crash on it.
    }
}

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        trySend(firebaseAuth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

@Composable
fun AppNavigation(auth: FirebaseAuth = Firebase.auth) {
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    var isArabic by remember { mutableStateOf(true) }
    val strings = stringsFor(isArabic)
    val layoutDirection = if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        val user = currentUser
        if (user == null) {
            Scaffold(contentWindowInsets = WindowInsets.safeDrawing) { innerPadding ->
                GoogleSignInScreen(
                    isArabic = isArabic,
                    strings = strings,
                    onToggleLanguage = { isArabic = !isArabic },
                    onAuthSuccess = {},
                    modifier = Modifier.padding(innerPadding)
                )
            }
        } else {
            val isAdminUser = user.isEmailVerified &&
                user.email.equals(FirestoreRideRepository.ADMIN_EMAIL, ignoreCase = true)

            key(user.uid) {
                AuthenticatedFayoumApp(
                    firebaseUser = user,
                    isAdminUser = isAdminUser,
                    initialArabic = isArabic,
                    onLanguageSynced = { isArabic = it }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedFayoumApp(
    firebaseUser: FirebaseUser,
    isAdminUser: Boolean,
    initialArabic: Boolean,
    onLanguageSynced: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: FayoumViewModel = viewModel(
        key = firebaseUser.uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val dbId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(dbId)
                val repo = FirestoreRideRepository(db = db)
                FayoumViewModel(
                    repository = repo,
                    currentUserId = firebaseUser.uid,
                    isAdmin = isAdminUser,
                    defaultDisplayName = firebaseUser.displayName.orEmpty()
                )
            }
        }
    )

    // Register this device for ride push notifications (functions/ sender).
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(firebaseUser.uid) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        scope.launch {
            try {
                val token = FirebaseMessaging.getInstance().token.await()
                viewModel.registerFcmToken(token)
            } catch (_: Exception) {
                // No Play services / placeholder config: push stays off, app works.
            }
        }
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val userState by viewModel.observedUserState.collectAsStateWithLifecycle()
    val driverProfile by viewModel.currentDriverProfile.collectAsStateWithLifecycle()
    val riderRides by viewModel.riderRides.collectAsStateWithLifecycle()
    val driverRides by viewModel.driverRides.collectAsStateWithLifecycle()
    val searchingRides by viewModel.searchingRides.collectAsStateWithLifecycle()
    val onlineDrivers by viewModel.onlineApprovedDrivers.collectAsStateWithLifecycle()
    val allDrivers by viewModel.combinedAdminDrivers.collectAsStateWithLifecycle()
    val adminStats by viewModel.adminStats.collectAsStateWithLifecycle()
    val supportTickets by viewModel.supportTickets.collectAsStateWithLifecycle()
    val driverDocuments by viewModel.currentDriverDocuments.collectAsStateWithLifecycle()

    val effectiveArabic = state.isArabic
    val strings = stringsFor(effectiveArabic)
    val layoutDirection = if (effectiveArabic) LayoutDirection.Rtl else LayoutDirection.Ltr

    fun toggleLang() {
        val next = !state.isArabic
        viewModel.toggleLanguage()
        onLanguageSynced(next)
    }

    fun handleSignOut() {
        DriverLocationService.stop(context)
        GoogleAuthHelper.signOut(credentialManager = credentialManager, scope = scope)
    }

    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        when (val resolved = userState) {
            FsUiState.Loading -> {
                Scaffold(contentWindowInsets = WindowInsets.safeDrawing) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator()
                            Text(
                                text = strings.loadingAccount,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            }

            is FsUiState.Error -> {
                Scaffold(contentWindowInsets = WindowInsets.safeDrawing) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = resolved.message,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Button(onClick = { handleSignOut() }) {
                                Text(strings.signOut)
                            }
                        }
                    }
                }
            }

            is FsUiState.Success -> {
                val activeUser = resolved.data
                if (activeUser == null) {
                    Scaffold(contentWindowInsets = WindowInsets.safeDrawing) { innerPadding ->
                        GoogleProfileSetupScreen(
                            googleEmail = firebaseUser.email,
                            state = state,
                            strings = strings,
                            onToggleLanguage = ::toggleLang,
                            onSignOutGoogle = ::handleSignOut,
                            onPhoneChange = viewModel::updatePhoneInput,
                            onNameChange = viewModel::updateNameInput,
                            onRoleChange = viewModel::updateRoleInput,
                            onSaveProfile = viewModel::saveGoogleProfile,
                            onDeleteAccount = {
                                DriverLocationService.stop(context)
                                viewModel.deleteAccount()
                            },
                            modifier = Modifier.padding(innerPadding)
                        )
                    }
                } else {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val useRail = maxWidth >= 700.dp
                        val currentTab = if (state.activeTab == MainTab.ADMIN && !isAdminUser) {
                            MainTab.RIDER
                        } else {
                            state.activeTab
                        }

                        Scaffold(
                            contentWindowInsets = WindowInsets.safeDrawing,
                            topBar = {
                                TopAppBar(
                                    title = {
                                        Text(
                                            text = strings.appTitle,
                                            fontWeight = FontWeight.Bold
                                        )
                                    },
                                    colors = TopAppBarDefaults.topAppBarColors(
                                        containerColor = MaterialTheme.colorScheme.surface
                                    ),
                                    actions = {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            shape = MaterialTheme.shapes.small,
                                            onClick = { viewModel.switchRole(activeUser.role) },
                                            modifier = Modifier.testTag("switch_role_chip")
                                        ) {
                                            Text(
                                                text = if (activeUser.role == "driver") strings.roleDriver else strings.roleRider,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                            )
                                        }
                                        TextButton(
                                            onClick = ::toggleLang,
                                            modifier = Modifier.testTag("topbar_language_toggle")
                                        ) {
                                            Icon(
                                                Icons.Rounded.Language,
                                                contentDescription = "Toggle language",
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = if (state.isArabic) "EN" else "عربي",
                                                modifier = Modifier.padding(start = 4.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = ::handleSignOut,
                                            modifier = Modifier.testTag("sign_out_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                                contentDescription = strings.signOut
                                            )
                                        }
                                    }
                                )
                            },
                            bottomBar = {
                                if (!useRail) {
                                    NavigationBar {
                                        NavigationBarItem(
                                            selected = currentTab == MainTab.RIDER,
                                            onClick = { viewModel.selectTab(MainTab.RIDER) },
                                            icon = {
                                                Icon(
                                                    imageVector = if (currentTab == MainTab.RIDER) {
                                                        Icons.Rounded.PersonPinCircle
                                                    } else {
                                                        Icons.Outlined.PersonPinCircle
                                                    },
                                                    contentDescription = strings.navRider
                                                )
                                            },
                                            label = { Text(strings.navRider) },
                                            modifier = Modifier.testTag("nav_rider_tab")
                                        )
                                        NavigationBarItem(
                                            selected = currentTab == MainTab.DRIVER,
                                            onClick = { viewModel.selectTab(MainTab.DRIVER) },
                                            icon = {
                                                Icon(
                                                    imageVector = if (currentTab == MainTab.DRIVER) {
                                                        Icons.Rounded.DirectionsCar
                                                    } else {
                                                        Icons.Outlined.DirectionsCar
                                                    },
                                                    contentDescription = strings.navDriver
                                                )
                                            },
                                            label = { Text(strings.navDriver) },
                                            modifier = Modifier.testTag("nav_driver_tab")
                                        )
                                        if (isAdminUser) {
                                            NavigationBarItem(
                                                selected = currentTab == MainTab.ADMIN,
                                                onClick = { viewModel.selectTab(MainTab.ADMIN) },
                                                icon = {
                                                    Icon(
                                                        imageVector = if (currentTab == MainTab.ADMIN) {
                                                            Icons.Rounded.AdminPanelSettings
                                                        } else {
                                                            Icons.Outlined.AdminPanelSettings
                                                        },
                                                        contentDescription = strings.navAdmin
                                                    )
                                                },
                                                label = { Text(strings.navAdmin) },
                                                modifier = Modifier.testTag("nav_admin_tab")
                                            )
                                        }
                                    }
                                }
                            }
                        ) { innerPadding ->
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                            ) {
                                if (state.streamError != null) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.errorContainer,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = state.streamError!!,
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                                style = MaterialTheme.typography.bodySmall,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextButton(onClick = viewModel::dismissStreamError) {
                                                Text(if (state.isArabic) "إخفاء" else "Dismiss")
                                            }
                                        }
                                    }
                                }

                                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    if (useRail) {
                                        NavigationRail {
                                            NavigationRailItem(
                                                selected = currentTab == MainTab.RIDER,
                                                onClick = { viewModel.selectTab(MainTab.RIDER) },
                                                icon = {
                                                    Icon(
                                                        imageVector = if (currentTab == MainTab.RIDER) {
                                                            Icons.Rounded.PersonPinCircle
                                                        } else {
                                                            Icons.Outlined.PersonPinCircle
                                                        },
                                                        contentDescription = strings.navRider
                                                    )
                                                },
                                                label = { Text(strings.navRider) }
                                            )
                                            NavigationRailItem(
                                                selected = currentTab == MainTab.DRIVER,
                                                onClick = { viewModel.selectTab(MainTab.DRIVER) },
                                                icon = {
                                                    Icon(
                                                        imageVector = if (currentTab == MainTab.DRIVER) {
                                                            Icons.Rounded.DirectionsCar
                                                        } else {
                                                            Icons.Outlined.DirectionsCar
                                                        },
                                                        contentDescription = strings.navDriver
                                                    )
                                                },
                                                label = { Text(strings.navDriver) }
                                            )
                                            if (isAdminUser) {
                                                NavigationRailItem(
                                                    selected = currentTab == MainTab.ADMIN,
                                                    onClick = { viewModel.selectTab(MainTab.ADMIN) },
                                                    icon = {
                                                        Icon(
                                                            imageVector = if (currentTab == MainTab.ADMIN) {
                                                                Icons.Rounded.AdminPanelSettings
                                                            } else {
                                                                Icons.Outlined.AdminPanelSettings
                                                            },
                                                            contentDescription = strings.navAdmin
                                                        )
                                                    },
                                                    label = { Text(strings.navAdmin) }
                                                )
                                            }
                                        }
                                    }

                                    when (currentTab) {
                                        MainTab.RIDER -> RiderScreen(
                                            state = state,
                                            strings = strings,
                                            rides = riderRides,
                                            onlineDrivers = onlineDrivers,
                                            onMapModeChange = viewModel::setMapPinMode,
                                            onMapTap = viewModel::selectMapCoordinate,
                                            onGpsLoadingChange = viewModel::setRiderGpsLoading,
                                            onGpsLocationSuccess = viewModel::applyRiderGpsLocation,
                                            onGpsLocationError = { denied ->
                                                viewModel.notifyLocationError(isDriver = false, permissionDenied = denied)
                                            },
                                            onPickupNameChange = viewModel::updatePickupCustomName,
                                            onDestinationNameChange = viewModel::updateDestinationCustomName,
                                            onSelectPickup = viewModel::selectPickupPlace,
                                            onSelectDestination = viewModel::selectDestinationPlace,
                                            onSwapPlaces = viewModel::swapPlaces,
                                            onSelectVehicle = viewModel::selectVehicle,
                                            onRequestRide = { viewModel.requestRide(activeUser) },
                                            onCancelRide = viewModel::cancelRide,
                                            onRateRide = viewModel::rateRide,
                                            supportFeedback = state.supportFeedback,
                                            isSupportSending = state.isSupportSending,
                                            onSubmitSupportTicket = { subject, message ->
                                                viewModel.submitSupportTicket(activeUser, subject, message)
                                            }
                                        )

                                        MainTab.DRIVER -> DriverScreen(
                                            state = state,
                                            strings = strings,
                                            driverProfile = driverProfile,
                                            searchingRides = searchingRides,
                                            driverRides = driverRides,
                                            onLicenseNameChange = viewModel::updateLicenseName,
                                            onDriverLicenseChange = viewModel::updateDriverLicense,
                                            onVehicleLicenseChange = viewModel::updateVehicleLicense,
                                            onVehicleModelChange = viewModel::updateVehicleModel,
                                            onVehicleColorChange = viewModel::updateVehicleColor,
                                            onPlateChange = viewModel::updatePlate,
                                            onVehicleConditionChange = viewModel::updateVehicleCondition,
                                            onVehicleTypeChange = viewModel::updateDriverVehicleType,
                                            onTaxiTermsAcceptedChange = viewModel::updateTaxiStrictTermsAccepted,
                                            onCharterAcceptedChange = viewModel::updateDriverCharterAccepted,
                                            onSubmitVehicle = { viewModel.submitDriverVehicle(activeUser) },
                                            onToggleOnline = viewModel::toggleDriverOnline,
                                            onSelectHub = viewModel::updateDriverLocationHub,
                                            onGpsLoadingChange = viewModel::setDriverGpsLoading,
                                            onGpsLocationSuccess = viewModel::applyDriverGpsLocation,
                                            onGpsLocationError = { denied ->
                                                viewModel.notifyLocationError(isDriver = true, permissionDenied = denied)
                                            },
                                            onAcceptRide = { rideId -> viewModel.acceptRide(rideId, activeUser.name) },
                                            onMarkArrived = viewModel::markRideArrived,
                                            onStartRide = viewModel::startRide,
                                            onCompleteRide = viewModel::completeRide,
                                            onCancelRide = viewModel::cancelRide,
                                            supportFeedback = state.supportFeedback,
                                            isSupportSending = state.isSupportSending,
                                            onSubmitSupportTicket = { subject, message ->
                                                viewModel.submitSupportTicket(activeUser, subject, message)
                                            },
                                            driverDocuments = driverDocuments,
                                            onUploadDocument = viewModel::uploadDriverDocument
                                        )

                                        MainTab.ADMIN -> if (isAdminUser) {
                                            AdminScreen(
                                                state = state,
                                                strings = strings,
                                                drivers = allDrivers,
                                                stats = adminStats,
                                                onSelectFilter = viewModel::setAdminFilter,
                                                onApproveDriver = viewModel::approveDriver,
                                                onSuspendDriver = viewModel::suspendDriver,
                                                supportTickets = supportTickets,
                                                onResolveSupportTicket = viewModel::resolveSupportTicket,
                                                onReviewDocuments = viewModel::reviewDriverDocuments,
                                                onOpenDocument = { path ->
                                                    viewModel.openDriverDocument(path) { url ->
                                                        if (url != null) {
                                                            val intent = android.content.Intent(
                                                                android.content.Intent.ACTION_VIEW,
                                                                android.net.Uri.parse(url)
                                                            )
                                                            context.startActivity(intent)
                                                        }
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                                DeleteAccountButton(
                                    isArabic = state.isArabic,
                                    isDeleting = state.isDeletingAccount,
                                    feedback = state.accountFeedback,
                                    onDeleteAccount = {
                                        DriverLocationService.stop(context)
                                        viewModel.deleteAccount()
                                    },
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
