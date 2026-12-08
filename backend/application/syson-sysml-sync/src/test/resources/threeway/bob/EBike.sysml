package EBike {
    doc /* Electric bike catalogue. */
    attribute def Mass;
    attribute def Energy;
    part def Basket;
    part def Battery {
        attribute capacity : Energy;
        attribute weight : Mass;
    }
    part def Wheel;
    part def Bike {
        attribute weight : Mass;
        part frontWheel : Wheel;
        part rearWheel : Wheel;
        part basket : Basket;
    }
    part def Charger;
}
