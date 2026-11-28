package Power {
    port def PowerPort;
    interface def Cable {
        end port source : PowerPort;
        end port sink : ~PowerPort;
    }
    part def Battery {
        port terminal : PowerPort;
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
        interface motorCable : Cable connect battery.terminal to motor.input;
        interface lampCable : Cable connect battery.terminal to lamp.input;
    }
}
