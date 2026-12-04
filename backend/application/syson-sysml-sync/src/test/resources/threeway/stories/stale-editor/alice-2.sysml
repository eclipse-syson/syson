package Bike {
    private import ScalarValues::*;

    part def Frame {
        attribute mass : Real;
    }
    part def Wheel {
        attribute diameter : Real;
        attribute width : Real;
    }
    part def Seat;
    part def Bike {
        doc /* A city bike. */
        part mainFrame : Frame;
        part frontWheel : Wheel;
        part rearWheel : Wheel;
        part seat : Seat;
    }
}
