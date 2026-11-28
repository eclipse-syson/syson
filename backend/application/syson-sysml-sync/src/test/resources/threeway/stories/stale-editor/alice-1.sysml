package Bike {
    private import ScalarValues::*;

    part def Frame {
        attribute mass : Real;
    }
    part def Wheel {
        attribute diameter : Real;
    }
    part def Saddle;
    part def Bike {
        doc /* A city bike. */
        part mainFrame : Frame;
        part frontWheel : Wheel;
        part rearWheel : Wheel;
        part saddle : Saddle;
    }
}
