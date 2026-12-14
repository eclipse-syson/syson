package Architecture {
    private import Definitions::*;
    private import ScalarValues::*;

    part car {
        part engine : Battery;
        part wheels : Wheel [4];
    }
}
