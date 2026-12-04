package Bike {
    private import ScalarValues::*;

    part def Frame {
        attribute mass : Real;
    }
    part def Hoop {
        attribute diameter : Real;
        attribute width : Real;
    }
    part def Bike {
        part mainFrame : Frame;
        part frontWheel : Hoop;
        part rearWheel : Hoop;
    }
}
