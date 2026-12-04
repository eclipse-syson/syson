package Trace {
    part def Sensor;
    part def Filter;
    part def Logger;
    part def Display;
    dependency feeds from Sensor to Filter, Logger;
    dependency shows from Filter, Logger to Display;
}
