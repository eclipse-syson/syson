package Architecture {
    private import Definitions::*;
    private import ScalarValues::*;

    part car {
        attribute mass : Real;
        part engine : Engine;
        part tyres : Wheel [4];
        part battery : Definitions::Battery;
    }
}
