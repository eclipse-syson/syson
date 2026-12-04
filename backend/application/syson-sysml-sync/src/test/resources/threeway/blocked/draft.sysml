package EBike {
    part def Battery;
    package Accessories {
        part def Bell;
        part def Charger;
    }
    part def Bike {
        part battery : Battery;
        part charger : Accessories::Charger;
    }
    part def Saddle;
}
