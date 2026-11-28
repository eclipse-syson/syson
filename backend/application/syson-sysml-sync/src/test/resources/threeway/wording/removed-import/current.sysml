package Kitchen {
    package Appliances {
        part def Oven;
        part def Fridge;
    }

    part kitchen {
        part oven : Appliances::Oven;
    }
}
