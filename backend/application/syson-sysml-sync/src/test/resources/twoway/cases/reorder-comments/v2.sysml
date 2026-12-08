package Kitchen {
    doc /* Appliances of a kitchen. */
    part def Fridge;
    part def Oven;
    part def Dishwasher;

    comment Units /* Dimensions are given in millimeters. */

    part kitchen {
        part fridge : Fridge;
        part oven : Oven;
        part dishwasher : Dishwasher;
    }

    comment about kitchen::oven /* The oven is built in. */
}
