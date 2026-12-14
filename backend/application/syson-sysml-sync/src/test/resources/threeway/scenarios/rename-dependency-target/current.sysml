package Telemetry {
    part def Sensor;
    part def Logger {
        doc /* Records samples. */
    }
    part def Display;
    dependency feeds from Sensor to Logger, Display;
}
