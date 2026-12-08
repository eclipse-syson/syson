package Architecture {
    private import Definitions::*;
    private import ScalarValues::*;

    part car {
        attribute mass : Real;
        part motor : Motor;
        part tyres : Wheel [4];
        part battery : Definitions::Battery;
        part seat : Seat;
    }
}
