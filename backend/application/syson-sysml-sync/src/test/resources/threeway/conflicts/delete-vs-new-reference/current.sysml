package CityBike {
    part def Wheel;
    part def Basket;

    part def Bike {
        part wheels : Wheel[2];
        part basket : Basket;
    }
}
