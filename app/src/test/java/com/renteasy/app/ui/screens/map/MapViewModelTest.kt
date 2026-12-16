package com.renteasy.app.ui.screens.map

import androidx.lifecycle.viewModelScope
import com.renteasy.app.domain.model.GeoCoordinate
import com.renteasy.app.domain.model.LocationPrecision
import com.renteasy.app.domain.model.Property
import com.renteasy.app.domain.model.PropertyCategory
import com.renteasy.app.domain.model.PropertyStatus
import com.renteasy.app.domain.repository.PropertyRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MapViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val viewModels = mutableListOf<MapViewModel>()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        viewModels.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
    }

    @Test
    fun `only approved and available listings become pins using real coordinates`() =
        runTest(dispatcher) {
            val viewModel = createViewModel(
                listOf(
                    property("approved", PropertyStatus.APPROVED, latitude = 9.01, longitude = 38.77),
                    property("available", PropertyStatus.AVAILABLE, latitude = 9.02, longitude = 38.76),
                    property("reserved", PropertyStatus.RESERVED, latitude = 9.03, longitude = 38.75),
                    property("pending", PropertyStatus.PENDING, latitude = 9.04, longitude = 38.74),
                    property("rented", PropertyStatus.RENTED, latitude = 9.05, longitude = 38.73)
                )
            )
            val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.pins.collect()
            }
            advanceUntilIdle()

            assertEquals(listOf("approved", "available"), viewModel.pins.value.map { it.property.id })
            assertEquals(GeoCoordinate(9.01, 38.77), viewModel.pins.value.first().coordinate)
            assertTrue(viewModel.pins.value.none { it.property.id.contains("reserved") })
            collector.cancel()
        }

    @Test
    fun `legacy listings use centroids and unknown districts stay off the map`() =
        runTest(dispatcher) {
            val viewModel = createViewModel(
                listOf(
                    property("legacy-bole", PropertyStatus.APPROVED, district = "Bole"),
                    property("unknown", PropertyStatus.APPROVED, district = "Kirkos")
                )
            )
            val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.pins.collect()
            }
            advanceUntilIdle()

            val pin = viewModel.pins.value.single()
            assertEquals("legacy-bole", pin.property.id)
            assertEquals(GeoCoordinate(9.008, 38.789), pin.coordinate)
            assertEquals(LocationPrecision.APPROXIMATE, pin.precision)
            assertTrue(pin.isApproximate)
            collector.cancel()
        }

    @Test
    fun `search filters loaded pins and selecting a marker exposes its property`() =
        runTest(dispatcher) {
            val viewModel = createViewModel(
                listOf(
                    property(
                        id = "bole-apartment",
                        status = PropertyStatus.AVAILABLE,
                        title = "Sunny apartment",
                        district = "Bole",
                        category = PropertyCategory.APARTMENT
                    ),
                    property(
                        id = "piassa-office",
                        status = PropertyStatus.APPROVED,
                        title = "Central workspace",
                        district = "Piassa",
                        category = PropertyCategory.OFFICE
                    )
                )
            )
            val pinsCollector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.pins.collect()
            }
            val selectionCollector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.selectedProperty.collect()
            }
            advanceUntilIdle()

            viewModel.updateQuery("office")
            advanceUntilIdle()
            assertEquals(listOf("piassa-office"), viewModel.pins.value.map { it.property.id })

            viewModel.selectProperty("piassa-office")
            advanceUntilIdle()
            assertEquals("piassa-office", viewModel.selectedProperty.value?.property?.id)

            viewModel.updateQuery("no matching district")
            advanceUntilIdle()
            assertTrue(viewModel.pins.value.isEmpty())
            assertEquals(null, viewModel.selectedProperty.value)
            pinsCollector.cancel()
            selectionCollector.cancel()
        }

    @Test
    fun `camera updates preserve finite coordinates and clamp zoom`() {
        val viewModel = createViewModel(emptyList())

        viewModel.updateCamera(9.01, 38.75, 50f)
        assertEquals(MapCamera(9.01, 38.75, 20f), viewModel.camera.value)

        viewModel.updateCamera(Double.NaN, 38.75, 13f)
        assertEquals(MapCamera(9.01, 38.75, 20f), viewModel.camera.value)
    }

    private fun createViewModel(properties: List<Property>): MapViewModel =
        MapViewModel(FakePropertyRepository(properties)).also(viewModels::add)

    private fun property(
        id: String,
        status: PropertyStatus,
        title: String = "Listing $id",
        district: String = "Bole",
        category: PropertyCategory = PropertyCategory.HOUSE,
        latitude: Double? = null,
        longitude: Double? = null
    ) = Property(
        id = id,
        title = title,
        location = "$district, Addis Ababa",
        district = district,
        pricePerMonth = 25_000,
        status = status,
        images = emptyList(),
        category = category,
        latitude = latitude,
        longitude = longitude,
        locationPrecision = if (latitude != null) LocationPrecision.EXACT else null
    )
}

private class FakePropertyRepository(
    properties: List<Property>
) : PropertyRepository {
    override val isOffline: StateFlow<Boolean> = MutableStateFlow(false)
    override val lastSynced: StateFlow<Long?> = MutableStateFlow(null)
    private val properties = flowOf(properties)

    override fun getProperties(): Flow<List<Property>> = properties
    override fun getPropertiesByStatus(status: PropertyStatus): Flow<List<Property>> = flowOf(emptyList())
    override fun getPropertyById(id: String): Flow<Property?> = flowOf(null)
    override fun getPropertiesByOwner(ownerId: String): Flow<List<Property>> = flowOf(emptyList())
    override suspend fun addProperty(property: Property): Result<Unit> = Result.success(Unit)
    override suspend fun updatePropertyStatus(id: String, status: PropertyStatus): Result<Unit> =
        Result.success(Unit)
    override suspend fun deleteProperty(id: String): Result<Unit> = Result.success(Unit)
    override suspend fun updateProperty(property: Property): Result<Unit> = Result.success(Unit)
}
