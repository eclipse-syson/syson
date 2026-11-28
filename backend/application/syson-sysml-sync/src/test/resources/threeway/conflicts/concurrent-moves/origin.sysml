package Project {
    package Definitions {
        part def Sensor;
        part def Controller;
    }

    package Sensing {
    }

    package Devices {
    }

    package Architecture {
        private import Definitions::*;
        private import Sensing::*;
        private import Devices::*;

        part system {
            part sensor : Sensor;
        }
    }
}
