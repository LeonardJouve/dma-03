package ch.heigvd.iict.dma.wifirtt

import android.net.wifi.rtt.RangingResult
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.map
import ch.heigvd.iict.dma.wifirtt.config.MapConfig
import ch.heigvd.iict.dma.wifirtt.config.MapConfigs
import ch.heigvd.iict.dma.wifirtt.models.RangedAccessPoint
import com.lemmingapex.trilateration.NonLinearLeastSquaresSolver
import com.lemmingapex.trilateration.TrilaterationFunction
import org.apache.commons.math3.fitting.leastsquares.LevenbergMarquardtOptimizer

class WifiRttViewModel : ViewModel() {

    // PERMISSIONS MANAGEMENT
    private val _wifiRttPermissionsGranted = MutableLiveData<Boolean>(null)
    val wifiRttPermissionsGranted : LiveData<Boolean> get() = _wifiRttPermissionsGranted

    fun wifiRttPermissionsGrantedUpdate(granted : Boolean) {
        _wifiRttPermissionsGranted.postValue(granted)
    }

    // WIFI RTT AVAILABILITY MANAGEMENT
    private val _wifiRttEnabled = MutableLiveData<Boolean>(null)
    val wifiRttEnabled : LiveData<Boolean> get() = _wifiRttEnabled

    fun wifiRttEnabledUpdate(enabled : Boolean) {
        _wifiRttEnabled.postValue(enabled)
    }

    // WIFI RTT MEASURES MANAGEMENT
    private val _rangedAccessPoints = MutableLiveData(emptyList<RangedAccessPoint>())
    val rangedAccessPoints : LiveData<List<RangedAccessPoint>> = _rangedAccessPoints.map { l -> l.toList().map { el -> el.copy() } }

    // CONFIGURATION MANAGEMENT
    // TODO change map here
    private val _mapConfig = MutableLiveData(MapConfigs.levelB)
    val mapConfig : LiveData<MapConfig> get() = _mapConfig

    fun onNewRangingResults(newResults : List<RangingResult>) {
        val now = System.currentTimeMillis()
        // Current index by BSSID to merge new measurements.
        val current = _rangedAccessPoints.value.orEmpty()
            .associateBy { it.bssid }
            .toMutableMap()

        newResults.forEach { result ->
            val bssid = result.macAddress.toString().lowercase()
            val existing = current[bssid]
            if (existing == null) {
                // Newly observed AP.
                current[bssid] = RangedAccessPoint.newInstance(result).copy(bssid = bssid)
            } else {
                // Existing AP: refresh distance and timestamp.
                existing.update(result)
            }
        }

        // Keep APs visible for a short delay even if they temporarily disappear.
        val freshAccessPoints = current.values
            .filter { now - it.age <= ACCESS_POINT_TIMEOUT_MS }

        _rangedAccessPoints.postValue(freshAccessPoints)

        // when the list is updated, we also want to update estimated location
        estimateLocation()
    }

    // WIFI RTT ACCESS POINT LOCATIONS

    private val _estimatedPosition = MutableLiveData<DoubleArray>(null)
    val estimatedPosition : LiveData<DoubleArray> get() = _estimatedPosition

    private val _estimatedDistances = MutableLiveData<MutableMap<String, Double>>(mutableMapOf())
    val estimatedDistances : LiveData<Map<String, Double>> = _estimatedDistances.map { m -> m.toMap() }

    private val _debug = MutableLiveData(false)
    val debug : LiveData<Boolean> get() = _debug

    fun debugMode(debug: Boolean) {
        _debug.postValue(debug)
    }

    private fun estimateLocation() {
        val map = _mapConfig.value ?: return
        val rangedAccessPoints = _rangedAccessPoints.value.orEmpty()

        // Keep only APs whose position is known in the active map.
        val knownRangedAccessPoints = rangedAccessPoints
            .mapNotNull { rangedAp ->
                map.accessPointKnownLocations[rangedAp.bssid]?.let { knownAp ->
                    Pair(knownAp, rangedAp.distanceMm)
                }
            }

        // Distances displayed in map debug mode.
        val estimatedDistances = knownRangedAccessPoints
            .associate { (knownAp, distanceMm) -> knownAp.macAddress to distanceMm }
            .toMutableMap()
        _estimatedDistances.postValue(estimatedDistances)

        if (knownRangedAccessPoints.size < 3) {
            // 2D trilateration requires at least 3 points.
            _estimatedPosition.postValue(null)
            return
        }

        val positions = knownRangedAccessPoints
            .map { (knownAp, _) -> doubleArrayOf(knownAp.xMm.toDouble(), knownAp.yMm.toDouble()) }
            .toTypedArray()
        val distances = knownRangedAccessPoints
            .map { (_, distanceMm) -> distanceMm }
            .toDoubleArray()

        try {
            // Solve with non-linear least squares.
            val solver = NonLinearLeastSquaresSolver(
                TrilaterationFunction(positions, distances),
                LevenbergMarquardtOptimizer()
            )
            val location = solver.solve().point.toArray()
            // Format expected by the UI: [x, y, height].
            _estimatedPosition.postValue(doubleArrayOf(location[0], location[1], 0.0))
        } catch (_: Exception) {
            // If solver fails, hide position instead of showing inconsistent values.
            _estimatedPosition.postValue(null)
        }
    }

    companion object {
        private val TAG = WifiRttViewModel::class.simpleName
        private const val ACCESS_POINT_TIMEOUT_MS = 15_000L
    }

}