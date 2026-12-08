package Dynamics {
    private import ScalarValues::*;

    calc def Power {
        in force : Real;
        in speed : Real;
        return : Real = force * speed / 1000.0;
    }

    part def Car {
        attribute force : Real;
        attribute speed : Real;
        attribute efficiency : Real = 0.9;
        attribute power : Real = Power(force, speed) * efficiency;
        assert constraint speedLimit { speed <= 30.0 }
    }
}
