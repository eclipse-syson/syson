package Sensing {
    part def Sensor;
    part def Backup;
    part def Logger;
    part def Display;
    dependency from Sensor, Backup to Logger, Display;
}
