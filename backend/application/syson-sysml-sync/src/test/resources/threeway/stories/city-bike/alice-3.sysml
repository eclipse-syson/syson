package Bike {
    private import ScalarValues::*;

    part def Chassis {
        attribute mass : Real;
    }
    part def Wheel {
        doc /* Spoked wheel. */
        attribute diameter : Real;
        attribute width : Real;
    }
    part def Seat;
    part def Bike {
        doc /* A light city bike. */
        part mainFrame : Chassis;
        part frontWheel : Wheel;
        part seat : Seat;
        part light : Accessories::Light;
    }
    package Accessories {
        part def Light;
    }
}
