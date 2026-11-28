package EBike {
    doc /* Electric bike product line, 2027 edition. */
    attribute def Mass;
    attribute def Energy;
    part def Basket;
    part def Battery {
        attribute capacity : Energy;
        attribute weight : Mass;
    }
    part def Wheel;
    part def Motor;
    part def Bike {
        attribute weight : Mass;
        part frontWheel : Wheel;
        part rearWheel : Wheel;
        part motor : Motor;
        part basket : Basket;
    }
    part def Charger;
}
