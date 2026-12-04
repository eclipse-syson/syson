package EBike {
    doc /* Electric bike product line, 2027 edition. */
    attribute def Mass;
    attribute def Energy;
    part def Battery {
        attribute storedEnergy : Energy;
        attribute weight : Mass;
    }
    part def Wheel;
    part def Motor;
    part def Bike {
        attribute weight : Mass;
        part frontWheel : Wheel;
        part rearWheel : Wheel;
        part battery : Battery;
        part motor : Motor;
    }
}
