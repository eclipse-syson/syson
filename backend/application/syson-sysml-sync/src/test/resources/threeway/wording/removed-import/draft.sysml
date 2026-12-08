package Kitchen {
    private import Appliances::*;

    package Appliances {
        part def Oven;
        part def Fridge;
    }

    part kitchen {
        part oven : Oven;
        part fridge : Fridge;
    }
}
