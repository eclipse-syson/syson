package Project {
    package Definitions {
        part def Controller;
    }

    package Sensing {
        part def Sensor;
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
