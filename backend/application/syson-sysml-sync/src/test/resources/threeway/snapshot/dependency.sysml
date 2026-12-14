package Architecture {
    private import Definitions::*;
    private import ScalarValues::*;

    part car {
        part engine : Engine;
        part wheels : Wheel [4];
    }
    dependency powers from Battery to Engine, Wheel;
}
