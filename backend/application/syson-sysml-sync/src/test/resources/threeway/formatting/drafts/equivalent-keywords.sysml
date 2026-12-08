package Drone {
    private import ScalarValues::*;
    private import ISQ::*;
    private import SI::*;

    doc /* Quadcopter used for aerial inspections. */

    attribute def Charge specializes Real;

    port def PowerPort {
        out attribute voltage : Real;
    }

    part def Battery {
        attribute capacity : Real = 5000.0;
        attribute charge : Charge;
        port supply : PowerPort;
    }

    part def Motor {
        port power : ~PowerPort;
        attribute maxSpeed : Integer = 9000;
    }

    part def Camera;

    part def Quadcopter {
        attribute mass subsets ISQ::mass = 1.2 [kg];
        part battery defined by Battery;
        part motors : Motor [4];
        part camera : Camera [0..1];
    }

    enum def FlightMode {
        enum hover;
        enum cruise;
        enum land;
    }

    attribute def TakeOff;
    attribute def Land;

    state def FlightStates {
        entry; then grounded;
        state grounded;
        state flying;
        transition first grounded accept TakeOff then flying;
        transition first flying accept Land then grounded;
    }

    requirement def MassLimit {
        doc /* The quadcopter shall weigh less than the maximum mass. */
        subject drone : Quadcopter;
        attribute massMax :> ISQ::mass;
        require constraint { drone.mass <= massMax }
    }

    requirement quadcopterMass defined by MassLimit {
        attribute redefines massMax = 2 [kg];
    }
}
