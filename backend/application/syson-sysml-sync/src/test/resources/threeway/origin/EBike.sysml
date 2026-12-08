package EBike {
    doc /* Electric bike product line. */
    attribute def Mass;
    attribute def Energy;
    part def Basket;
    part def Battery {
        attribute capacity : Energy;
    }
    part def Wheel;
    part def Bike {
        attribute weight : Mass;
        part frontWheel : Wheel;
        part rearWheel : Wheel;
        part basket;
    }
}
