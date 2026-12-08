package Trace {
    part def Sensor;
    part def Filter;
    part def Recorder;
    part def Display;
    dependency feeds from Sensor to Filter, Recorder;
    dependency shows from Filter, Recorder to Display;
}
