package PowerTrain {
    private import ScalarValues::*;

    port def TorquePort {
        out attribute torque : Real;
        in attribute speed : Real;
    }

    interface def Shaft {
        end port drive : TorquePort;
        end port driven : ~TorquePort;
    }

    part def Engine {
        doc /* Internal combustion engine. */
        port output : TorquePort;
    }

    part def Gearbox {
        port input : ~TorquePort;
        port output : TorquePort;
    }

    part def Wheel {
        port input : ~TorquePort;
    }

    part powerTrain {
        part engine : Engine;
        part gearbox : Gearbox;
        part rearWheel : Wheel;
        interface engineToGearbox : Shaft connect engine.output to gearbox.input;
        interface gearboxToWheel : Shaft connect gearbox.output to rearWheel.input;
    }
}
