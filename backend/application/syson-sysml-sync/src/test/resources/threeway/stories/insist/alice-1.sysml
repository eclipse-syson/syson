package Bike {
    part def Wheel;
    part def RacingWheel :> Wheel;
    part def CityWheel :> Wheel;
    part def Bike {
        part frontWheel : RacingWheel;
    }
}
