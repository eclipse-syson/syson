package Drone {
    private import ScalarValues::*;
    private import ISQ::*;
    private import SI::*;

    doc /* Quadcopter used for aerial inspections. */

    attribute def Charge :> Real;

    port def PowerPort {
        out attribute voltage : Real;
    }

    part def Battery {
        doc /* Lithium polymer pack. */
        attribute capacity : Real = 6000.0;
        attribute charge : Charge;
        port supply : PowerPort;
    }

    part def Motor {
        port power : ~PowerPort;
        attribute maxSpeed : Integer = 9500;
    }

    part def Gimbal;

    part def Antenna;

    part def Propeller;

    part def Quadcopter {
        attribute mass :> ISQ::mass = 1.2 [kg];
        part battery : Battery;
        part motors : Motor [4];
        part camera : Gimbal [0..1];
    }

    enum def FlightMode {
        enum hover;
        enum cruise;
        enum land;
        enum emergency;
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

    requirement droneMass : MassLimit {
        attribute :>> massMax = 2 [kg];
    }
}
