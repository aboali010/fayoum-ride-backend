package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AdminStats
import com.example.data.CombinedDriverAdminRow
import com.example.data.DriverLicenseFs
import com.example.data.DriverProfileFs
import com.example.data.FayoumCatalog
import com.example.data.FayoumPlace
import com.example.data.FirestoreRideRepository
import com.example.data.RideFs
import com.example.data.RideQuote
import com.example.data.UserProfileFs
import com.example.data.VehicleTier
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MainTab {
    RIDER,
    DRIVER,
    ADMIN
}

enum class MapPinMode {
    PICKUP,
    DESTINATION
}

sealed interface FsUiState<out T> {
    data object Loading : FsUiState<Nothing>
    data class Success<T>(val data: T) : FsUiState<T>
    data class Error(val message: String) : FsUiState<Nothing>
}

data class FayoumUiState(
    val isArabic: Boolean = true,
    val activeTab: MainTab = MainTab.RIDER,
    // WhatsApp OTP onboarding fields (post-Google-Sign-In)
    val phoneInput: String = "",
    val nameInput: String = "",
    val roleInput: String = "rider",
    val otpCodeInput: String = "",
    val otpPendingPhone: String? = null,
    val generatedOtpPreview: String? = null,
    val isLocalTestOtp: Boolean = false,
    val showLocalOtpFallback: Boolean = false,
    val isAuthLoading: Boolean = false,
    val authError: String? = null,
    // Rider fields
    val mapPinMode: MapPinMode = MapPinMode.PICKUP,
    val pickupPlace: FayoumPlace = FayoumCatalog.PLACES[0],
    val destinationPlace: FayoumPlace = FayoumCatalog.PLACES[3],
    val selectedVehicle: VehicleTier = VehicleTier.ECONOMY,
    val currentQuote: RideQuote = FayoumCatalog.calculateQuote(
        FayoumCatalog.PLACES[0],
        FayoumCatalog.PLACES[3]
    ),
    val riderFeedback: String? = null,
    val isRiderGpsLoading: Boolean = false,
    // Driver fields
    val licenseNameInput: String = "",
    val driverLicenseInput: String = "",
    val vehicleLicenseInput: String = "",
    val vehicleModelInput: String = "",
    val vehicleColorInput: String = "",
    val plateInput: String = "",
    val vehicleConditionInput: String = "ممتازة",
    val driverVehicleTypeInput: VehicleTier = VehicleTier.ECONOMY,
    val taxiStrictTermsAccepted: Boolean = false,
    val driverCharterAccepted: Boolean = false,
    val driverHubPlace: FayoumPlace = FayoumCatalog.PLACES[0],
    val driverFeedback: String? = null,
    val isDriverGpsLoading: Boolean = false,
    // Admin fields
    val adminFilterStatus: String = "pending",
    val adminFeedback: String? = null,
    // Stream error banner
    val streamError: String? = null
)

class FayoumViewModel(
    private val repository: FirestoreRideRepository,
    val currentUserId: String,
    val isAdmin: Boolean,
    defaultDisplayName: String = ""
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        FayoumUiState(nameInput = defaultDisplayName.trim())
    )
    val uiState: StateFlow<FayoumUiState> = _uiState.asStateFlow()

    private var didPrefillDriverForm = false

    val observedUserState: StateFlow<FsUiState<UserProfileFs?>> =
        repository.observeUser(currentUserId)
            .map<UserProfileFs?, FsUiState<UserProfileFs?>> { profile ->
                if (profile != null && _uiState.value.activeTab == MainTab.RIDER && profile.role == "driver") {
                    // Only nudge initial tab when first loading profile
                }
                FsUiState.Success(profile)
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing user profile", rootError)
                emit(FsUiState.Error(rootError.localizedMessage ?: "Failed to load user profile"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), FsUiState.Loading)

    val currentDriverProfile: StateFlow<DriverProfileFs?> =
        repository.observeDriver(currentUserId)
            .resilientState(null, "Error observing driver profile")

    val currentDriverLicense: StateFlow<DriverLicenseFs?> =
        repository.observeDriverLicense(currentUserId)
            .resilientState(null, "Error observing driver license")

    val riderRides: StateFlow<List<RideFs>> =
        repository.observeRiderRides(currentUserId)
            .resilientState(emptyList(), "Error observing rider rides")

    val driverRides: StateFlow<List<RideFs>> =
        repository.observeDriverRides(currentUserId)
            .resilientState(emptyList(), "Error observing driver rides")

    val searchingRides: StateFlow<List<RideFs>> =
        repository.observeSearchingRides()
            .resilientState(emptyList(), "Error observing searching rides")

    val onlineApprovedDrivers: StateFlow<List<DriverProfileFs>> =
        repository.observeOnlineApprovedDrivers()
            .resilientState(emptyList(), "Error observing online drivers")

    private val adminUsers: Flow<List<UserProfileFs>> =
        if (isAdmin) repository.observeAllUsers() else flowOf(emptyList())

    private val adminDrivers: Flow<List<DriverProfileFs>> =
        if (isAdmin) repository.observeAllDrivers() else flowOf(emptyList())

    private val adminLicenses: Flow<List<DriverLicenseFs>> =
        if (isAdmin) repository.observeAllDriverLicenses() else flowOf(emptyList())

    private val adminRides: Flow<List<RideFs>> =
        if (isAdmin) repository.observeAllRides() else flowOf(emptyList())

    val combinedAdminDrivers: StateFlow<List<CombinedDriverAdminRow>> = combine(
        adminDrivers,
        adminLicenses,
        adminRides
    ) { drivers, licenses, rides ->
        val licenseByDriverId = licenses.associateBy { it.driverId.ifEmpty { it.id } }
        val ridesByDriverId = rides.filter { !it.driverId.isNullOrBlank() }.groupBy { it.driverId!! }
        drivers.map { driver ->
            val key = driver.driverId.ifEmpty { driver.id }
            val driverTrips = ridesByDriverId[key].orEmpty()
            val completedTrips = driverTrips.filter { it.status == "completed" }
            val ratedTrips = completedTrips.mapNotNull { it.rating }
            val avg = if (ratedTrips.isNotEmpty()) ratedTrips.average() else null
            CombinedDriverAdminRow(
                driver = driver,
                license = licenseByDriverId[key],
                avgRating = avg,
                ratedCount = ratedTrips.size,
                completedCount = completedTrips.size
            )
        }
    }.resilientState(emptyList(), "Error observing admin driver queue")

    val adminStats: StateFlow<AdminStats> = combine(
        adminUsers,
        adminDrivers,
        adminRides
    ) { users, drivers, rides ->
        val completed = rides.filter { it.status == "completed" }
        AdminStats(
            totalUsers = users.size,
            totalDrivers = drivers.size,
            pendingDrivers = drivers.count { it.status == "pending" },
            approvedDrivers = drivers.count { it.status == "approved" },
            onlineDrivers = drivers.count { it.status == "approved" && it.online },
            totalRides = rides.size,
            completedRides = completed.size,
            grossRevenueEgp = completed.sumOf { it.price },
            commissionRevenueEgp = completed.sumOf { it.commission }
        )
    }.resilientState(AdminStats(), "Error observing admin stats")

    init {
        viewModelScope.launch {
            currentDriverLicense.collect { lic ->
                if (lic != null && !didPrefillDriverForm) {
                    val current = _uiState.value
                    if (
                        current.licenseNameInput.isBlank() &&
                        current.driverLicenseInput.isBlank() &&
                        current.plateInput.isBlank()
                    ) {
                        didPrefillDriverForm = true
                        _uiState.update {
                            it.copy(
                                licenseNameInput = lic.licenseName,
                                driverLicenseInput = lic.driverLicenseNumber,
                                vehicleLicenseInput = lic.vehicleLicenseNumber,
                                vehicleModelInput = lic.vehicleModel,
                                vehicleColorInput = lic.vehicleColor,
                                plateInput = lic.plate,
                                vehicleConditionInput = lic.vehicleCondition.ifBlank { "ممتازة" },
                                driverVehicleTypeInput = VehicleTier.fromKey(lic.vehicleType)
                            )
                        }
                    }
                }
            }
        }
    }

    private fun <T> Flow<T>.resilientState(initialValue: T, logLabel: String): StateFlow<T> =
        this.catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, logLabel, rootError)
            _uiState.update { it.copy(streamError = rootError.localizedMessage ?: logLabel) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), initialValue)

    fun dismissStreamError() {
        _uiState.update { it.copy(streamError = null) }
    }

    fun toggleLanguage() {
        _uiState.update { it.copy(isArabic = !it.isArabic) }
    }

    fun selectTab(tab: MainTab) {
        if (tab == MainTab.ADMIN && !isAdmin) return
        _uiState.update {
            it.copy(
                activeTab = tab,
                riderFeedback = null,
                driverFeedback = null,
                adminFeedback = null
            )
        }
    }

    // --- WhatsApp OTP Onboarding Actions ---

    fun updatePhoneInput(phone: String) {
        _uiState.update { it.copy(phoneInput = phone, authError = null) }
    }

    fun updateNameInput(name: String) {
        _uiState.update { it.copy(nameInput = name, authError = null) }
    }

    fun updateRoleInput(role: String) {
        _uiState.update { it.copy(roleInput = role, authError = null) }
    }

    fun updateOtpInput(code: String) {
        _uiState.update { it.copy(otpCodeInput = code, authError = null) }
    }

    fun saveGoogleProfile() {
        val state = _uiState.value
        val phone = state.phoneInput.trim()
        if (phone.isNotEmpty() && !FayoumCatalog.isValidEgyptianPhone(phone)) {
            _uiState.update {
                it.copy(
                    authError = if (state.isArabic)
                        "رقم الهاتف اختياري؛ إذا أدخلته فاكتب رقمًا مصريًا صحيحًا"
                    else "Phone is optional; if provided, enter a valid Egyptian number."
                )
            }
            return
        }
        if (state.nameInput.trim().isEmpty()) {
            _uiState.update {
                it.copy(authError = if (state.isArabic) "اكتب اسمك أولاً" else "Please enter your name.")
            }
            return
        }
        _uiState.update { it.copy(isAuthLoading = true, authError = null) }
        viewModelScope.launch {
            val result = repository.saveVerifiedUserProfile(
                userId = currentUserId,
                name = state.nameInput,
                phone = phone,
                role = state.roleInput
            )
            result.onSuccess { profile ->
                _uiState.update {
                    it.copy(
                        isAuthLoading = false,
                        activeTab = if (profile.role == "driver") MainTab.DRIVER else MainTab.RIDER,
                        authError = null
                    )
                }
            }.onFailure { error ->
                Log.w(TAG, "Could not save Google profile", error)
                _uiState.update {
                    it.copy(
                        isAuthLoading = false,
                        authError = if (state.isArabic)
                            "تعذر حفظ الحساب. تحقق من اتصال الإنترنت وحاول مرة أخرى."
                        else "Could not save your profile. Check your connection and try again."
                    )
                }
            }
        }
    }

    fun requestOtp() {
        val state = _uiState.value
        _uiState.update {
            it.copy(
                isAuthLoading = true,
                authError = null,
                showLocalOtpFallback = false
            )
        }
        viewModelScope.launch {
            val result = repository.requestOtp(state.phoneInput)
            result.onSuccess { cleanPhone ->
                _uiState.update {
                    it.copy(
                        isAuthLoading = false,
                        otpPendingPhone = cleanPhone,
                        // LRM (\u200E) prevents RTL bidirectional text from flipping '+' to the right side
                        generatedOtpPreview = "\u200E+2$cleanPhone",
                        isLocalTestOtp = false,
                        showLocalOtpFallback = false,
                        otpCodeInput = "",
                        authError = null
                    )
                }
            }.onFailure { err ->
                val code = err.message.orEmpty()
                val canOfferLocalFallback = code != "INVALID_PHONE"
                val msg = when {
                    code == "INVALID_PHONE" -> if (state.isArabic) {
                        "رقم الموبايل مش مظبوط، لازم يبدأ بـ 01 ويكون 11 رقم"
                    } else {
                        "Invalid phone number. Enter an 11-digit Egyptian number starting with 01."
                    }
                    code == "MISSING_AKEDLY_CONFIG" -> if (state.isArabic) {
                        "مفاتيح الواتساب (AKEDLY_API_KEY و AKEDLY_PIPELINE_ID) مش متضافة في Secrets. تقدر تضيفهم أو تجرب الدخول بكود تجريبي محلي تحت."
                    } else {
                        "Akedly keys are missing in Secrets. Add them or use the local test code below."
                    }
                    code == "AKEDLY_KEY_EQUALS_PIPELINE" -> if (state.isArabic) {
                        "أنت حاطط رقم الـ Pipeline ID مكان الـ API Key! هات مفتاح API Key الحقيقي من لوحة Akedly (Developers -> API keys) وحطه في AKEDLY_API_KEY في Secrets."
                    } else {
                        "AKEDLY_API_KEY cannot be the same as AKEDLY_PIPELINE_ID. Copy your API Key from Akedly Developers -> API keys into Secrets."
                    }
                    code.startsWith("AKEDLY_API:401:") -> {
                        val details = code.removePrefix("AKEDLY_API:401:")
                        if (state.isArabic) {
                            "مفتاح AKEDLY_API_KEY مرفوض من Akedly (401: $details). اتأكد إنك حاطط القيم صح في Secrets، أو استخدم الكود التجريبي المحلي تحت."
                        } else {
                            "Akedly rejected AKEDLY_API_KEY (401: $details). Verify Secrets values, or use the local test code below."
                        }
                    }
                    code.startsWith("AKEDLY_API:") -> {
                        val details = code.removePrefix("AKEDLY_API:")
                        if (state.isArabic) "رفض من خدمة Akedly ($details)" else "Akedly error ($details)"
                    }
                    code.startsWith("AKEDLY_NON_JSON:") -> {
                        val status = code.removePrefix("AKEDLY_NON_JSON:")
                        if (state.isArabic) {
                            "استجابة غير متوقعة من سيرفر الواتساب (HTTP $status). تأكد من الإنترنت أو جرب الكود التجريبي المحلي."
                        } else {
                            "Unexpected response from WhatsApp server (HTTP $status)."
                        }
                    }
                    code.startsWith("AKEDLY_NETWORK:") -> {
                        val detail = code.removePrefix("AKEDLY_NETWORK:")
                        if (state.isArabic) {
                            "تعذر الوصول لسيرفر الواتساب ($detail). تأكد من الإنترنت، أو اضغط على الكود التجريبي المحلي تحت."
                        } else {
                            "Cannot reach WhatsApp server ($detail). Check internet or use the local test code below."
                        }
                    }
                    else -> if (state.isArabic) {
                        "في مشكلة في الاتصال بسيرفر الواتساب ($code). تقدر تستخدم الكود التجريبي المحلي تحت."
                    } else {
                        "WhatsApp connection error ($code). You can use the local test code below."
                    }
                }
                _uiState.update {
                    it.copy(
                        isAuthLoading = false,
                        authError = msg,
                        showLocalOtpFallback = canOfferLocalFallback
                    )
                }
            }
        }
    }

    fun requestLocalTestOtp() {
        val state = _uiState.value
        _uiState.update { it.copy(isAuthLoading = true, authError = null) }
        viewModelScope.launch {
            val result = repository.requestLocalTestOtp(state.phoneInput)
            result.onSuccess { localCode ->
                _uiState.update {
                    it.copy(
                        isAuthLoading = false,
                        otpPendingPhone = state.phoneInput.trim(),
                        generatedOtpPreview = localCode,
                        isLocalTestOtp = true,
                        showLocalOtpFallback = false,
                        otpCodeInput = "",
                        authError = null
                    )
                }
            }.onFailure {
                val msg = if (state.isArabic) {
                    "رقم الموبايل مش مظبوط، لازم يبدأ بـ 01 ويكون 11 رقم"
                } else {
                    "Invalid phone number. Enter an 11-digit Egyptian number starting with 01."
                }
                _uiState.update { it.copy(isAuthLoading = false, authError = msg) }
            }
        }
    }

    fun verifyOtp() {
        val state = _uiState.value
        val phone = state.otpPendingPhone ?: return
        _uiState.update { it.copy(isAuthLoading = true, authError = null) }
        viewModelScope.launch {
            val result = repository.verifyOtpAndSaveUserProfile(
                userId = currentUserId,
                phone = phone,
                code = state.otpCodeInput,
                name = state.nameInput,
                role = state.roleInput
            )
            result.onSuccess { user ->
                val initialTab = if (user.role == "driver") MainTab.DRIVER else MainTab.RIDER
                _uiState.update {
                    it.copy(
                        isAuthLoading = false,
                        activeTab = initialTab,
                        otpPendingPhone = null,
                        generatedOtpPreview = null,
                        isLocalTestOtp = false,
                        showLocalOtpFallback = false,
                        otpCodeInput = "",
                        authError = null
                    )
                }
            }.onFailure { err ->
                val code = err.message.orEmpty()
                val msg = when {
                    code == "OTP_EXPIRED" -> if (state.isArabic) "الكود انتهت صلاحيته أو مش موجود" else "OTP expired or not found"
                    code == "OTP_MISMATCH" -> if (state.isArabic) "الكود غلط يا بطل، جرب تاني" else "Incorrect OTP code, please try again"
                    code == "OTP_MAX_ATTEMPTS" -> if (state.isArabic) "تجاوزت عدد المحاولات المسموحة، اطلب كود جديد" else "Too many attempts, request a new OTP"
                    code == "MISSING_AKEDLY_CONFIG" -> if (state.isArabic) "مفاتيح Akedly مش متضافة في Secrets" else "Akedly keys are missing in Secrets"
                    code.startsWith("AKEDLY_API:") -> {
                        val details = code.removePrefix("AKEDLY_API:")
                        if (state.isArabic) "خطأ من خدمة Akedly ($details)" else "Akedly error ($details)"
                    }
                    else -> if (state.isArabic) "مشكلة في التحقق من الكود، جرب تاني" else "Could not verify OTP, please try again"
                }
                _uiState.update { it.copy(isAuthLoading = false, authError = msg) }
            }
        }
    }

    fun cancelOtpStep() {
        _uiState.update {
            it.copy(
                otpPendingPhone = null,
                generatedOtpPreview = null,
                isLocalTestOtp = false,
                showLocalOtpFallback = false,
                otpCodeInput = "",
                authError = null
            )
        }
    }

    fun switchRole(currentRole: String) {
        val newRole = if (currentRole == "rider") "driver" else "rider"
        viewModelScope.launch {
            val result = repository.switchUserRole(currentUserId, newRole)
            if (result.isSuccess) {
                val targetTab = if (newRole == "driver") MainTab.DRIVER else MainTab.RIDER
                _uiState.update { it.copy(activeTab = targetTab) }
            }
        }
    }

    // --- Rider actions ---

    fun setMapPinMode(mode: MapPinMode) {
        _uiState.update { it.copy(mapPinMode = mode, riderFeedback = null) }
    }

    fun selectMapCoordinate(lat: Double, lng: Double) {
        val customPlace = FayoumCatalog.customMapPlace(lat, lng)
        _uiState.update { state ->
            when (state.mapPinMode) {
                MapPinMode.PICKUP -> state.copy(
                    pickupPlace = customPlace,
                    currentQuote = FayoumCatalog.calculateQuote(customPlace, state.destinationPlace),
                    mapPinMode = MapPinMode.DESTINATION,
                    riderFeedback = null
                )
                MapPinMode.DESTINATION -> state.copy(
                    destinationPlace = customPlace,
                    currentQuote = FayoumCatalog.calculateQuote(state.pickupPlace, customPlace),
                    riderFeedback = null
                )
            }
        }
    }

    fun setRiderGpsLoading(loading: Boolean) {
        _uiState.update { it.copy(isRiderGpsLoading = loading) }
    }

    fun applyRiderGpsLocation(rawLat: Double, rawLng: Double) {
        val inFayoum = rawLat in 29.10..29.60 && rawLng in 30.30..31.10
        val place = FayoumCatalog.customMapPlace(rawLat, rawLng)
        _uiState.update { state ->
            val msg = if (inFayoum) {
                if (state.isArabic) "تم تحديد نقطة الانطلاق من موقعك الحالي بالـ GPS" else "Pickup updated from your live GPS location"
            } else {
                if (state.isArabic) {
                    "موقع الـ GPS الحالي خارج نطاق واحة الفيوم؛ تم تثبيت أقرب نقطة على الخريطة"
                } else {
                    "Current GPS is outside Al-Fayoum Oasis; pinned nearest point inside the map"
                }
            }
            state.copy(
                pickupPlace = place,
                currentQuote = FayoumCatalog.calculateQuote(place, state.destinationPlace),
                mapPinMode = MapPinMode.DESTINATION,
                isRiderGpsLoading = false,
                riderFeedback = msg
            )
        }
    }

    fun notifyLocationError(isDriver: Boolean, permissionDenied: Boolean) {
        _uiState.update { state ->
            val msg = if (permissionDenied) {
                if (state.isArabic) {
                    "محتاجين إذن الموقع (GPS) عشان نحدد مكانك تلقائياً، أو حدده بإيدك على الخريطة"
                } else {
                    "Location permission is needed for live GPS, or tap the map manually."
                }
            } else {
                if (state.isArabic) {
                    "تعذر قراءة موقع الـ GPS حالياً. تأكد من تفعيل الموقع أو حدده على الخريطة."
                } else {
                    "Could not get GPS location right now. Check GPS settings or tap the map."
                }
            }
            if (isDriver) {
                state.copy(isDriverGpsLoading = false, driverFeedback = msg)
            } else {
                state.copy(isRiderGpsLoading = false, riderFeedback = msg)
            }
        }
    }

    fun updatePickupCustomName(name: String) {
        _uiState.update { state ->
            val updated = state.pickupPlace.copy(nameAr = name, nameEn = name)
            state.copy(pickupPlace = updated, riderFeedback = null)
        }
    }

    fun updateDestinationCustomName(name: String) {
        _uiState.update { state ->
            val updated = state.destinationPlace.copy(nameAr = name, nameEn = name)
            state.copy(destinationPlace = updated, riderFeedback = null)
        }
    }

    fun selectPickupPlace(place: FayoumPlace) {
        _uiState.update { state ->
            state.copy(
                pickupPlace = place,
                currentQuote = FayoumCatalog.calculateQuote(place, state.destinationPlace),
                riderFeedback = null
            )
        }
    }

    fun selectDestinationPlace(place: FayoumPlace) {
        _uiState.update { state ->
            state.copy(
                destinationPlace = place,
                currentQuote = FayoumCatalog.calculateQuote(state.pickupPlace, place),
                riderFeedback = null
            )
        }
    }

    fun swapPlaces() {
        _uiState.update { state ->
            val newFrom = state.destinationPlace
            val newTo = state.pickupPlace
            state.copy(
                pickupPlace = newFrom,
                destinationPlace = newTo,
                currentQuote = FayoumCatalog.calculateQuote(newFrom, newTo),
                riderFeedback = null
            )
        }
    }

    fun selectVehicle(tier: VehicleTier) {
        _uiState.update { it.copy(selectedVehicle = tier, riderFeedback = null) }
    }

    fun requestRide(currentUser: UserProfileFs) {
        val state = _uiState.value
        viewModelScope.launch {
            if (currentUser.role != "rider") {
                repository.switchUserRole(currentUserId, "rider")
            }
            val result = repository.requestRide(
                riderId = currentUserId,
                riderName = currentUser.name,
                from = state.pickupPlace,
                to = state.destinationPlace,
                tier = state.selectedVehicle
            )
            result.onSuccess {
                val msg = if (state.isArabic) {
                    "طلبك اتبعت للسواقين اللي أونلاين في الفيوم"
                } else {
                    "Ride requested! Broadcasting to online drivers in Al-Fayoum."
                }
                _uiState.update { it.copy(riderFeedback = msg) }
            }.onFailure { err ->
                val msg = if (err.message == "SAME_ORIGIN_DESTINATION") {
                    if (state.isArabic) "لازم تختار وجهة مختلفة عن مكان الركوب" else "Please choose a destination different from your pickup."
                } else {
                    if (state.isArabic) "تعذر إرسال طلب المشوار، جرب تاني" else "Failed to request ride, please try again."
                }
                _uiState.update { it.copy(riderFeedback = msg) }
            }
        }
    }

    fun cancelRide(rideId: String) {
        viewModelScope.launch {
            repository.cancelRide(rideId)
        }
    }

    fun rateRide(rideId: String, rating: Int) {
        viewModelScope.launch {
            repository.rateRide(rideId, rating)
        }
    }

    // --- Driver actions ---

    fun updateLicenseName(value: String) {
        _uiState.update { it.copy(licenseNameInput = value, driverFeedback = null) }
    }

    fun updateDriverLicense(value: String) {
        _uiState.update { it.copy(driverLicenseInput = value, driverFeedback = null) }
    }

    fun updateVehicleLicense(value: String) {
        _uiState.update { it.copy(vehicleLicenseInput = value, driverFeedback = null) }
    }

    fun updateVehicleModel(value: String) {
        _uiState.update { it.copy(vehicleModelInput = value, driverFeedback = null) }
    }

    fun updateVehicleColor(value: String) {
        _uiState.update { it.copy(vehicleColorInput = value, driverFeedback = null) }
    }

    fun updatePlate(value: String) {
        _uiState.update { it.copy(plateInput = value, driverFeedback = null) }
    }

    fun updateVehicleCondition(value: String) {
        _uiState.update { it.copy(vehicleConditionInput = value, driverFeedback = null) }
    }

    fun updateDriverVehicleType(tier: VehicleTier) {
        _uiState.update { it.copy(driverVehicleTypeInput = tier, driverFeedback = null) }
    }

    fun updateTaxiStrictTermsAccepted(accepted: Boolean) {
        _uiState.update { it.copy(taxiStrictTermsAccepted = accepted, driverFeedback = null) }
    }

    fun updateDriverCharterAccepted(accepted: Boolean) {
        _uiState.update { it.copy(driverCharterAccepted = accepted, driverFeedback = null) }
    }

    fun submitDriverVehicle(currentUser: UserProfileFs) {
        val state = _uiState.value
        if (!state.driverCharterAccepted) {
            _uiState.update {
                it.copy(
                    driverFeedback = if (state.isArabic) {
                        "لازم توافق على ميثاق التعامل المحترم ولائحة المكافآت والعقوبات الأول"
                    } else {
                        "Please accept the Driver Conduct Charter & Rewards/Penalties policy first."
                    }
                )
            }
            return
        }
        if (state.driverVehicleTypeInput == VehicleTier.TAXI && !state.taxiStrictTermsAccepted) {
            _uiState.update {
                it.copy(
                    driverFeedback = if (state.isArabic) {
                        "لتسجيل تاكسي، لازم توافق على الشروط الصارمة للتاكسي (الالتزام بتسعيرة التطبيق، الرخصة السارية، النظافة والتكييف، ومنع التدخين)"
                    } else {
                        "To register a Taxi, you must accept the strict Taxi terms (app fare compliance, valid taxi permit, clean A/C cabin, no smoking)."
                    }
                )
            }
            return
        }
        viewModelScope.launch {
            if (currentUser.role != "driver") {
                repository.switchUserRole(currentUserId, "driver")
            }
            val result = repository.registerDriverVehicle(
                userId = currentUserId,
                driverDisplayName = currentUser.name,
                driverPhone = currentUser.phone,
                licenseName = state.licenseNameInput,
                driverLicenseNumber = state.driverLicenseInput,
                vehicleLicenseNumber = state.vehicleLicenseInput,
                vehicleModel = state.vehicleModelInput,
                vehicleColor = state.vehicleColorInput,
                plate = state.plateInput,
                vehicleCondition = state.vehicleConditionInput,
                vehicleType = state.driverVehicleTypeInput.key,
                lat = state.driverHubPlace.lat,
                lng = state.driverHubPlace.lng
            )
            result.onSuccess {
                val msg = if (state.isArabic) {
                    "بياناتك اتبعتت وهيتم مراجعتها والموافقة عليها من الإدارة"
                } else {
                    "Vehicle submitted and pending admin review!"
                }
                _uiState.update { it.copy(driverFeedback = msg) }
            }.onFailure { err ->
                val msg = if (err.message == "VEHICLE_FIELDS_REQUIRED") {
                    if (state.isArabic) {
                        "اكتب الاسم اللي في الرخصة ورخصة القيادة ورخصة العربية والموديل واللون واللوحة والحالة"
                    } else {
                        "Please fill in license name, driver license, vehicle license, model, color, plate, and condition."
                    }
                } else {
                    if (state.isArabic) "تعذر حفظ بيانات السواق، جرب تاني" else "Failed to submit vehicle details."
                }
                _uiState.update { it.copy(driverFeedback = msg) }
            }
        }
    }

    fun toggleDriverOnline(online: Boolean) {
        val state = _uiState.value
        val hub = state.driverHubPlace
        viewModelScope.launch {
            val result = repository.setDriverOnline(currentUserId, online, hub.lat, hub.lng)
            result.onFailure {
                val msg = if (state.isArabic) {
                    "لازم يتم الموافقة عليك من الإدارة الأول"
                } else {
                    "Your driver account must be approved by an admin first."
                }
                _uiState.update { it.copy(driverFeedback = msg) }
            }
        }
    }

    fun updateDriverLocationHub(place: FayoumPlace) {
        val isOnline = currentDriverProfile.value?.online == true
        val isApproved = currentDriverProfile.value?.status == "approved"
        _uiState.update { it.copy(driverHubPlace = place, driverFeedback = null) }
        if (isApproved) {
            viewModelScope.launch {
                repository.updateDriverLocation(currentUserId, isOnline, place.lat, place.lng)
            }
        }
    }

    fun setDriverGpsLoading(loading: Boolean) {
        _uiState.update { it.copy(isDriverGpsLoading = loading) }
    }

    fun applyDriverGpsLocation(rawLat: Double, rawLng: Double) {
        val inFayoum = rawLat in 29.10..29.60 && rawLng in 30.30..31.10
        val place = FayoumCatalog.customMapPlace(rawLat, rawLng)
        val currentProfile = currentDriverProfile.value
        val isOnline = currentProfile?.online == true
        val isApproved = currentProfile?.status == "approved"

        _uiState.update { state ->
            val msg = if (inFayoum) {
                if (state.isArabic) "تم تحديث موقع السواق بالـ GPS" else "Driver location updated via GPS"
            } else {
                if (state.isArabic) {
                    "موقع الـ GPS خارج نطاق واحة الفيوم؛ تم تثبيت أقرب نقطة على الخريطة"
                } else {
                    "GPS is outside Al-Fayoum Oasis; pinned nearest point in the map"
                }
            }
            state.copy(
                driverHubPlace = place,
                isDriverGpsLoading = false,
                driverFeedback = msg
            )
        }
        if (isApproved) {
            viewModelScope.launch {
                repository.updateDriverLocation(currentUserId, isOnline, place.lat, place.lng)
            }
        }
    }

    fun acceptRide(rideId: String, driverDisplayName: String) {
        val state = _uiState.value
        viewModelScope.launch {
            val result = repository.acceptRide(rideId, currentUserId, driverDisplayName)
            result.onSuccess {
                val msg = if (state.isArabic) "تم قبول الرحلة" else "Ride accepted!"
                _uiState.update { it.copy(driverFeedback = msg) }
            }.onFailure { err ->
                val msg = when (err.message) {
                    "NOT_APPROVED" -> if (state.isArabic) "لازم يتم الموافقة عليك الأول" else "Driver approval required first."
                    else -> if (state.isArabic) "الرحلة دي اتقبلت خلاص" else "This ride was already accepted."
                }
                _uiState.update { it.copy(driverFeedback = msg) }
            }
        }
    }

    fun markRideArrived(rideId: String) {
        viewModelScope.launch { repository.markArrived(rideId) }
    }

    fun startRide(rideId: String) {
        viewModelScope.launch { repository.startRide(rideId) }
    }

    fun completeRide(rideId: String) {
        viewModelScope.launch { repository.completeRide(rideId) }
    }

    // --- Admin actions (protected by Firestore rules & role check) ---

    fun setAdminFilter(status: String) {
        _uiState.update { it.copy(adminFilterStatus = status) }
    }

    fun approveDriver(driverId: String) {
        if (!isAdmin) return
        val isAr = _uiState.value.isArabic
        viewModelScope.launch {
            repository.approveDriver(driverId)
                .onSuccess {
                    _uiState.update {
                        it.copy(adminFeedback = if (isAr) "تمت الموافقة على السواق بنجاح" else "Driver approved successfully")
                    }
                }
                .onFailure {
                    _uiState.update {
                        it.copy(adminFeedback = if (isAr) "فشلت الموافقة على السواق" else "Failed to approve driver")
                    }
                }
        }
    }

    fun suspendDriver(driverId: String) {
        if (!isAdmin) return
        val isAr = _uiState.value.isArabic
        viewModelScope.launch {
            repository.suspendDriver(driverId)
                .onSuccess {
                    _uiState.update {
                        it.copy(adminFeedback = if (isAr) "تم إيقاف السواق" else "Driver suspended")
                    }
                }
                .onFailure {
                    _uiState.update {
                        it.copy(adminFeedback = if (isAr) "فشل إيقاف السواق" else "Failed to suspend driver")
                    }
                }
        }
    }

    private companion object {
        const val TAG = "FayoumVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
