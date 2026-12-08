package Kitchen {
    doc /* Appliances of a kitchen. */
    part def Oven;
    part def Fridge;
    part def Dishwasher;

    comment Units /* Dimensions are given in centimeters. */

    part kitchen {
        part oven : Oven;
        part fridge : Fridge;
        part dishwasher : Dishwasher;
    }
}
