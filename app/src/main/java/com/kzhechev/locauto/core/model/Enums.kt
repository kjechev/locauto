package com.kzhechev.locauto.core.model

// Names are persisted in the database and in backups. Never rename or remove a constant.

enum class EnergyType { PETROL, DIESEL, LPG, CNG, ELECTRIC }

enum class EntryType { FUEL, SERVICE, REPAIR, TIRES, EXPENSE, ODOMETER }

enum class ServiceItemKind {
    ENGINE_OIL, OIL_FILTER, AIR_FILTER, CABIN_FILTER, FUEL_FILTER, SPARK_PLUGS, TIMING_BELT,
    BRAKE_PADS, BRAKE_DISCS, BRAKE_FLUID, COOLANT, TRANSMISSION_OIL, BATTERY, LPG_FILTERS, OTHER,
}

enum class ExpenseCategory {
    INSURANCE_LIABILITY, INSURANCE_CASCO, VIGNETTE, ROAD_TAX, INSPECTION, WASH, PARKING, FINE,
    TOLL, ACCESSORIES, OTHER,
}

enum class TireAction { SWAP, NEW_SET, ROTATION, REPAIR }

enum class TireSeason { SUMMER, WINTER, ALL_SEASON }
