package Power {
    port def PowerPort;
    interface def Cable {
        end port source : PowerPort;
        end port sink : ~PowerPort;
    }
    part def Battery {
        port output : PowerPort;
    }
    part def Motor {
        port input : ~PowerPort;
    }
    part def Lamp {
        port input : ~PowerPort;
    }
    part system {
        part battery : Battery;
        part motor : Motor;
        part lamp : Lamp;
        interface motorCable : Cable connect battery.output to motor.input;
        interface lampCable : Cable connect battery.output to lamp.input;
    }
}
