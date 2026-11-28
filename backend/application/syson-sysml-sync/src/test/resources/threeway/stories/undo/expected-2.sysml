package Bike {
    private import ScalarValues::*;

    part def Frame {
        attribute mass : Real;
    }
    part def Wheel {
        attribute diameter : Real;
    }
    part def Bell {
        part clapper;
    }
    part def Bike {
        part mainFrame : Frame;
        part frontWheel : Wheel;
        part rearWheel : Wheel;
    }
}
