package Telemetry {
    part def Sensor;
    part def Logger;
    part def Display;
    dependency feeds from Sensor to Logger, Display;
}
