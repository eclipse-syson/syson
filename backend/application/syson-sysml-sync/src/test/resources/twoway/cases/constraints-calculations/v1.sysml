package Dynamics {
    private import ScalarValues::*;

    calc def Power {
        in force : Real;
        in speed : Real;
        return : Real = force * speed;
    }

    part def Car {
        attribute force : Real;
        attribute speed : Real;
        attribute power : Real = Power(force, speed);
        assert constraint speedLimit { speed <= 50.0 }
    }
}
