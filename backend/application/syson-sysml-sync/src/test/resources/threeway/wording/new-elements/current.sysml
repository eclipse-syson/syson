package Kitchen {
    private import ScalarValues::*;
    private import Appliances::*;

    package Appliances {
        part def Appliance;
        part def Oven specializes Appliance;
    }

    part kitchen {
        part oven : Oven {
            attribute power : Real;
        }
    }
}
