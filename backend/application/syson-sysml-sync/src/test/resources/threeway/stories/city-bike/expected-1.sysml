package Bike {
    private import ScalarValues::*;

    part def Chassis {
        attribute mass : Real;
    }
    part def Wheel {
        attribute diameter : Real;
    }
    part def Saddle;
    part def Bike {
        doc /* A city bike. */
        part mainFrame : Chassis;
        part frontWheel : Wheel;
        part rearWheel : Wheel;
        part saddle : Saddle;
    }
    part def Light;
}
