package com.yashit.drivedeck.data

/**
 * Plain-words dictionary of common SAE J1979 OBD-II Diagnostic Trouble Codes (DTCs),
 * with strong coverage of diesel, turbo, EGR, DPF, fuel rail, and sensor faults
 * relevant to the Mahindra XUV300 W6 Diesel and everyday passenger vehicles.
 *
 * Read-only reference — never guesses a code that was not returned by the ECU.
 */
object DtcDictionary {

    private val CODES: Map<String, DtcEntry> = listOf(
        // Fuel & Air Metering
        DtcEntry("P0100", "Mass Air Flow circuit", "The airflow sensor signal is missing or erratic.", "Check air filter, intake hose leaks, and MAF connector before driving long distances.", "CAUTION"),
        DtcEntry("P0101", "Mass Air Flow range", "Measured intake air does not match what the engine expects.", "Inspect air filter, boost pipe leaks, or a dirty MAF sensor.", "CAUTION"),
        DtcEntry("P0102", "Mass Air Flow low", "Airflow sensor voltage is lower than expected.", "Check MAF wiring harness and clean sensor carefully.", "CAUTION"),
        DtcEntry("P0103", "Mass Air Flow high", "Airflow sensor voltage is higher than expected.", "Check for intake air leaks or short in MAF wiring.", "CAUTION"),
        DtcEntry("P0106", "MAP / Boost pressure range", "Manifold/boost pressure reading looks inaccurate.", "Inspect boost hoses, intercooler pipes, and MAP sensor.", "CAUTION"),
        DtcEntry("P0107", "MAP / Boost sensor low", "Pressure sensor signal is unusually low.", "Check MAP connector and vacuum/wiring.", "CAUTION"),
        DtcEntry("P0108", "MAP / Boost sensor high", "Pressure sensor signal is unusually high.", "Possible faulty MAP sensor or stuck boost control.", "CAUTION"),
        DtcEntry("P0110", "Intake Air Temp circuit", "Intake air temperature sensor circuit has a fault.", "Check IAT sensor plug near the airbox.", "CAUTION"),
        DtcEntry("P0113", "Intake Air Temp high", "IAT sensor reads extremely cold or open circuit.", "Unplugged or failed air temperature sensor.", "CAUTION"),
        DtcEntry("P0115", "Coolant Temp circuit", "Engine coolant temperature sensor circuit fault.", "Check coolant level and ECT sensor connector.", "URGENT"),
        DtcEntry("P0116", "Coolant Temp range", "Coolant temperature signal changed unexpectedly.", "Monitor temperature gauge; thermostat may be stuck.", "CAUTION"),
        DtcEntry("P0117", "Coolant Temp low", "Sensor reads abnormally high temperature (shorted).", "Stop if engine seems hot; inspect coolant & sensor.", "URGENT"),
        DtcEntry("P0118", "Coolant Temp high", "Sensor reads abnormally cold (open circuit).", "Check ECT plug and wiring; radiator fan may run full speed.", "CAUTION"),
        DtcEntry("P0120", "Throttle Pedal/Position A", "Throttle position sensor A circuit fault.", "Drive gently; limp mode may occur. Have wiring checked.", "URGENT"),
        DtcEntry("P0128", "Coolant below thermostat", "Engine took too long to reach operating temperature.", "Likely thermostat stuck open; reduces fuel economy.", "INFO"),
        DtcEntry("P0130", "O2 Sensor Bank 1 Sensor 1", "Oxygen/lambda sensor circuit fault.", "Inspect O2 sensor wiring and exhaust leaks.", "CAUTION"),
        DtcEntry("P0135", "O2 Heater Bank 1 Sensor 1", "Oxygen sensor heater circuit fault.", "Higher emissions during cold start; inspect heater fuse/wiring.", "CAUTION"),
        DtcEntry("P0171", "System too lean", "Engine is getting too much air or too little fuel.", "Check intake leaks, fuel filter, or MAF sensor.", "CAUTION"),
        DtcEntry("P0172", "System too rich", "Too much fuel or restricted air intake.", "Inspect clogged air filter, injectors, or boost leak.", "CAUTION"),
        DtcEntry("P0180", "Fuel Temp Sensor circuit", "Diesel fuel temperature sensor circuit fault.", "Check fuel filter housing connector.", "CAUTION"),
        DtcEntry("P0190", "Fuel Rail Pressure circuit", "Common-rail fuel pressure sensor fault.", "Have rail sensor and harness inspected promptly.", "URGENT"),
        DtcEntry("P0191", "Fuel Rail Pressure range", "Fuel rail pressure is outside normal operating range.", "Check clogged diesel fuel filter or pressure regulator.", "URGENT"),
        DtcEntry("P0192", "Fuel Rail Pressure low", "Fuel rail pressure sensor reads too low.", "Avoid hard acceleration; inspect fuel supply & sensor.", "URGENT"),
        DtcEntry("P0193", "Fuel Rail Pressure high", "Fuel rail pressure sensor reads too high.", "Check fuel rail sensor connector and pressure control valve.", "URGENT"),

        // Injectors & Fuel Supply
        DtcEntry("P0201", "Injector 1 circuit", "Electrical fault in cylinder 1 fuel injector.", "Engine may misfire or vibrate; inspect connector/injector.", "URGENT"),
        DtcEntry("P0202", "Injector 2 circuit", "Electrical fault in cylinder 2 fuel injector.", "Engine may misfire; inspect connector/injector.", "URGENT"),
        DtcEntry("P0203", "Injector 3 circuit", "Electrical fault in cylinder 3 fuel injector.", "Engine may misfire; inspect connector/injector.", "URGENT"),
        DtcEntry("P0204", "Injector 4 circuit", "Electrical fault in cylinder 4 fuel injector.", "Engine may misfire; inspect connector/injector.", "URGENT"),
        DtcEntry("P0217", "Engine overheat condition", "ECU recorded excessive coolant temperature.", "Pull over safely, let engine cool, check coolant level.", "URGENT"),
        DtcEntry("P0234", "Turbo overboost", "Turbocharger produced more boost pressure than requested.", "Ease off throttle; check wastegate/VGT actuator and vacuum hoses.", "URGENT"),
        DtcEntry("P0236", "Turbo Boost Sensor A", "Boost pressure sensor signal out of range.", "Check intercooler pipes and boost sensor.", "CAUTION"),
        DtcEntry("P0237", "Turbo Boost Sensor low", "Boost sensor voltage is too low.", "Inspect wiring and boost solenoid hoses.", "CAUTION"),
        DtcEntry("P0238", "Turbo Boost Sensor high", "Boost sensor voltage is too high.", "Check boost control valve and intake piping.", "CAUTION"),
        DtcEntry("P0243", "Turbo Wastegate Solenoid", "Turbo boost control solenoid circuit fault.", "Power may feel reduced; check solenoid plug.", "CAUTION"),
        DtcEntry("P0263", "Cylinder 1 balance", "Cylinder 1 diesel contribution is out of balance.", "Have injector flow and compression checked.", "CAUTION"),
        DtcEntry("P0266", "Cylinder 2 balance", "Cylinder 2 diesel contribution is out of balance.", "Have injector flow checked.", "CAUTION"),
        DtcEntry("P0269", "Cylinder 3 balance", "Cylinder 3 diesel contribution is out of balance.", "Have injector flow checked.", "CAUTION"),
        DtcEntry("P0272", "Cylinder 4 balance", "Cylinder 4 diesel contribution is out of balance.", "Have injector flow checked.", "CAUTION"),
        DtcEntry("P0299", "Turbo underboost", "Turbocharger delivered less boost than expected.", "Commonly a split boost/intercooler hose or sticky VGT.", "CAUTION"),

        // Misfire / Crank / Cam
        DtcEntry("P0300", "Random/multiple misfire", "Engine detected irregular combustion across cylinders.", "Avoid hard driving; check fuel quality, glow plugs, or injectors.", "URGENT"),
        DtcEntry("P0301", "Cylinder 1 misfire", "Misfire detected on cylinder 1.", "Check injector, glow plug, or coil (petrol).", "URGENT"),
        DtcEntry("P0302", "Cylinder 2 misfire", "Misfire detected on cylinder 2.", "Check injector, glow plug, or coil (petrol).", "URGENT"),
        DtcEntry("P0303", "Cylinder 3 misfire", "Misfire detected on cylinder 3.", "Check injector, glow plug, or coil (petrol).", "URGENT"),
        DtcEntry("P0304", "Cylinder 4 misfire", "Misfire detected on cylinder 4.", "Check injector, glow plug, or coil (petrol).", "URGENT"),
        DtcEntry("P0335", "Crankshaft Position sensor", "No reliable signal from crankshaft position sensor.", "May cause hard starting or stalling; inspect promptly.", "URGENT"),
        DtcEntry("P0340", "Camshaft Position sensor", "Camshaft sensor signal fault.", "May cause extended cranking or limp mode.", "CAUTION"),
        DtcEntry("P0380", "Glow Plug circuit A", "Diesel glow plug/heater circuit fault.", "Cold starts may be harder or smoky; test glow plugs & relay.", "CAUTION"),
        DtcEntry("P0381", "Glow Plug indicator", "Dashboard glow plug indicator circuit fault.", "Check glow plug controller wiring.", "INFO"),
        DtcEntry("P0382", "Glow Plug circuit B", "Secondary glow plug heater circuit fault.", "Check glow plugs before cold mornings.", "CAUTION"),

        // EGR, DPF & Exhaust (Diesel Focus)
        DtcEntry("P0400", "EGR flow malfunction", "Exhaust gas recirculation flow is abnormal.", "Soot buildup or stuck EGR valve; common on city-driven diesels.", "CAUTION"),
        DtcEntry("P0401", "EGR insufficient flow", "Too little exhaust gas recirculating.", "Often carbon deposits in EGR valve or cooler passages.", "CAUTION"),
        DtcEntry("P0402", "EGR excessive flow", "Too much exhaust gas recirculating.", "EGR valve may be stuck partially open; may smoke or feel sluggish.", "CAUTION"),
        DtcEntry("P0403", "EGR control circuit", "Electrical fault in EGR actuator circuit.", "Inspect EGR connector and wiring harness.", "CAUTION"),
        DtcEntry("P0404", "EGR range/performance", "EGR valve position does not match command.", "Clean or test EGR valve movement.", "CAUTION"),
        DtcEntry("P0405", "EGR sensor A low", "EGR position sensor voltage too low.", "Inspect EGR plug/sensor.", "CAUTION"),
        DtcEntry("P0406", "EGR sensor A high", "EGR position sensor voltage too high.", "Inspect EGR plug/sensor.", "CAUTION"),
        DtcEntry("P0420", "Catalyst efficiency low", "Catalytic converter efficiency below threshold.", "Check exhaust leaks and oxygen sensors.", "CAUTION"),
        DtcEntry("P0480", "Cooling fan 1 control", "Radiator cooling fan relay/control fault.", "Watch coolant temperature carefully in traffic.", "URGENT"),
        DtcEntry("P0481", "Cooling fan 2 control", "Secondary cooling fan control fault.", "Watch coolant temp with A/C on in traffic.", "CAUTION"),
        DtcEntry("P0500", "Vehicle speed sensor", "Speed signal missing from transmission/ABS.", "Check wheel speed sensors if ABS lamp is also on.", "CAUTION"),
        DtcEntry("P0504", "Brake switch A/B", "Brake pedal switch signals disagree.", "Cruise control may disable; check brake lights too.", "CAUTION"),
        DtcEntry("P0530", "A/C pressure sensor", "Air conditioning refrigerant pressure sensor fault.", "A/C compressor may shut off to protect system.", "INFO"),
        DtcEntry("P0560", "System voltage fault", "Unstable or out-of-range battery voltage.", "Check battery health, terminals, and alternator belt.", "CAUTION"),
        DtcEntry("P0562", "System voltage low", "Charging voltage dropped below safe threshold.", "Test alternator output and battery immediately.", "URGENT"),
        DtcEntry("P0563", "System voltage high", "Charging voltage rose too high.", "Faulty alternator voltage regulator; risk to electronics.", "URGENT"),
        DtcEntry("P0571", "Brake switch A circuit", "Brake switch circuit issue.", "Check brake lights work before driving.", "CAUTION"),

        // Computer / Electrical / Pedal
        DtcEntry("P0600", "Serial comm link", "ECU internal/external serial communication error.", "Check battery voltage and module connectors.", "CAUTION"),
        DtcEntry("P0606", "ECM/PCM processor", "Engine computer reported an internal check fault.", "Have authorised service diagnose promptly.", "URGENT"),
        DtcEntry("P0620", "Alternator control", "Generator/alternator control circuit fault.", "Charging may stop; check alternator wiring & battery.", "URGENT"),
        DtcEntry("P0670", "Glow plug module", "Diesel glow plug control module fault.", "Cold starts may be difficult; inspect module & fuse.", "CAUTION"),
        DtcEntry("P0671", "Glow plug cylinder 1", "Cylinder 1 glow plug circuit fault.", "Replace faulty glow plug if confirmed.", "CAUTION"),
        DtcEntry("P0672", "Glow plug cylinder 2", "Cylinder 2 glow plug circuit fault.", "Replace faulty glow plug if confirmed.", "CAUTION"),
        DtcEntry("P0673", "Glow plug cylinder 3", "Cylinder 3 glow plug circuit fault.", "Replace faulty glow plug if confirmed.", "CAUTION"),
        DtcEntry("P0674", "Glow plug cylinder 4", "Cylinder 4 glow plug circuit fault.", "Replace faulty glow plug if confirmed.", "CAUTION"),
        DtcEntry("P0685", "Main relay control", "ECU main power relay circuit fault.", "Check relay box and corroded battery grounds.", "URGENT"),
        DtcEntry("P0700", "Transmission control", "Transmission controller requested engine warning lamp.", "Scan transmission module for exact sub-code.", "CAUTION"),
        DtcEntry("P0830", "Clutch pedal switch", "Clutch switch circuit issue.", "May affect cruise control or start-stop.", "INFO"),

        // DPF / Exhaust Temp / Rail Pressure (P2xxx)
        DtcEntry("P2002", "DPF efficiency low", "Diesel particulate filter efficiency below threshold.", "Check DPF soot load, differential pressure hoses, and highway regen.", "CAUTION"),
        DtcEntry("P2033", "Exhaust temp sensor 2 high", "Exhaust gas temperature sensor reading too high.", "Check EGT sensor wiring; avoid heavy load until checked.", "CAUTION"),
        DtcEntry("P2080", "Exhaust temp sensor range", "Exhaust temperature sensor 1 reading erratic.", "Needed for safe DPF regeneration; inspect sensor.", "CAUTION"),
        DtcEntry("P2100", "Throttle actuator motor", "Electronic throttle/air-flap motor circuit fault.", "Check intake throttle flap connector.", "CAUTION"),
        DtcEntry("P2101", "Throttle actuator range", "Throttle flap position out of expected range.", "Carbon buildup on throttle body may be sticking.", "CAUTION"),
        DtcEntry("P2122", "Pedal sensor D low", "Accelerator pedal sensor voltage low.", "Limp mode likely; inspect pedal connector.", "URGENT"),
        DtcEntry("P2138", "Pedal sensor mismatch", "Accelerator pedal dual-track sensors disagree.", "Safety limp mode active; have pedal inspected.", "URGENT"),
        DtcEntry("P2263", "Turbo boost performance", "Turbo system response deviated from target.", "Inspect boost hoses, VGT vane actuator, and filter.", "CAUTION"),
        DtcEntry("P2291", "Rail pressure slow start", "Fuel rail took too long to build pressure on crank.", "Check diesel fuel filter, priming, or injector leak-back.", "CAUTION"),
        DtcEntry("P242F", "DPF restriction (ash)", "Diesel particulate filter is heavily restricted.", "Needs forced regen or professional cleaning soon.", "URGENT"),
        DtcEntry("P2452", "DPF pressure sensor A", "Differential pressure sensor circuit fault.", "Check rubber pressure hoses near DPF for splits.", "CAUTION"),
        DtcEntry("P2453", "DPF pressure range", "DPF pressure sensor reading out of range.", "Often split hose or moisture in sensor line.", "CAUTION"),
        DtcEntry("P2454", "DPF pressure low", "DPF differential pressure voltage low.", "Inspect sensor wiring and hoses.", "CAUTION"),
        DtcEntry("P2455", "DPF pressure high", "DPF differential pressure voltage high.", "Inspect sensor wiring and blockage.", "CAUTION"),
        DtcEntry("P2463", "DPF soot accumulation", "DPF soot level exceeded normal threshold.", "Safe steady highway drive may help; otherwise service regen.", "URGENT"),

        // Network / Chassis / Body examples
        DtcEntry("U0001", "High-speed CAN bus", "Communication problem on main vehicle CAN network.", "Low battery or loose gateway connector can trigger this.", "CAUTION"),
        DtcEntry("U0100", "Lost comm with ECM", "Another module lost communication with engine ECU.", "Check battery terminals, fuses, and ground straps.", "URGENT"),
        DtcEntry("U0121", "Lost comm with ABS", "Communication lost with ABS/stability module.", "Drive carefully; ABS/ESP may be unavailable.", "URGENT"),
        DtcEntry("U0140", "Lost comm with BCM", "Lost communication with body control module.", "Check battery voltage and BCM fuses.", "CAUTION"),
        DtcEntry("U0155", "Lost comm with cluster", "Lost communication with instrument cluster.", "Inspect cluster connector and fuses.", "CAUTION"),
        DtcEntry("C0035", "Left front wheel speed", "ABS wheel speed sensor fault (front left).", "Clean tone ring/sensor; check cable.", "CAUTION"),
        DtcEntry("C0040", "Right front wheel speed", "ABS wheel speed sensor fault (front right).", "Clean tone ring/sensor; check cable.", "CAUTION"),
        DtcEntry("B1000", "Body control internal", "Body electronics module logged an internal alert.", "Check battery voltage first.", "INFO")
    ).associateBy { it.code }

    fun lookup(rawCode: String): DtcEntry {
        val code = rawCode.trim().uppercase()
        CODES[code]?.let { return it }

        val prefixDesc = when {
            code.startsWith("P0") -> "Generic powertrain code"
            code.startsWith("P1") -> "Manufacturer-specific powertrain code"
            code.startsWith("P2") -> "Generic powertrain / emissions code"
            code.startsWith("P3") -> "Powertrain / ignition code"
            code.startsWith("C") -> "Chassis / ABS / steering code"
            code.startsWith("B") -> "Body electronics / cabin code"
            code.startsWith("U") -> "Vehicle network (CAN) code"
            else -> "Diagnostic trouble code"
        }
        return DtcEntry(
            code = code,
            title = "$prefixDesc ($code)",
            explanation = "No plain-words entry in the offline dictionary for $code.",
            advice = "Look up $code for your exact engine variant, or share with a trusted mechanic.",
            severity = "CAUTION"
        )
    }

    /** Decode raw SAE J1979 Mode 03/07 response bytes into DTC strings (e.g. 0x03 0x00 -> P0300). */
    fun decodeTwoByteDtc(b1: Int, b2: Int): String? {
        if (b1 == 0 && b2 == 0) return null
        val typeChar = when ((b1 shr 6) and 0x03) {
            0 -> 'P'
            1 -> 'C'
            2 -> 'B'
            else -> 'U'
        }
        val d1 = (b1 shr 4) and 0x03
        val d2 = b1 and 0x0F
        val d3 = (b2 shr 4) and 0x0F
        val d4 = b2 and 0x0F
        return String.format("%c%d%X%X%X", typeChar, d1, d2, d3, d4)
    }
}
