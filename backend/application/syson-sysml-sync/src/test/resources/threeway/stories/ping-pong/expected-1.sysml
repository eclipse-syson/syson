package Bike {
    private import ScalarValues::*;

    part def Frame {
        attribute mass : Real;
    }
    part def Rim {
        attribute diameter : Real;
    }
    part def Bike {
        part mainFrame : Frame;
        part frontWheel : Rim;
        part rearWheel : Rim;
    }
}
