package Kitchen {
    private import ScalarValues::*;
    private import Appliances::*;

    package Appliances {
        part def Appliance;
        part def Oven specializes Appliance;
        part def Fridge specializes Appliance {
            attribute capacity : Real;
        }
    }

    part kitchen {
        part oven : Oven {
            attribute power : Real;
        }
        part fridge defined by Fridge;
    }

    comment about kitchen::oven /* Check the door seal. */
}
