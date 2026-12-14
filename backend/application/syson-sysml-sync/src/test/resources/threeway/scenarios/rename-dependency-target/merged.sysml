package Telemetry {
    part def Sensor;
    part def Buffer;
    part def Recorder {
        doc /* Records samples. */
    }
    part def Display;
    dependency feeds from Sensor to Recorder, Display;
}
