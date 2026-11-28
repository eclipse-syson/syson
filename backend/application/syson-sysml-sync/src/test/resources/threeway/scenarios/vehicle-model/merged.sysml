package ElectricVehicle {
    private import ScalarValues::*;
    private import ISQ::*;
    private import SI::*;

    package Definitions {
        attribute def ChargeLevel :> Real;

        port def PowerPort {
            out attribute current :> ISQ::electricCurrent;
        }

        interface def PowerLine {
            end port source : PowerPort;
            end port sink : ~PowerPort;
        }

        part def Battery {
            attribute capacity :> ISQ::energy;
            attribute level : ChargeLevel;
            port powerOut : PowerPort;
        }

        part def Motor {
            attribute maxPower :> ISQ::power;
            port powerIn : ~PowerPort;
        }

        part def Wheel {
            attribute diameter :> ISQ::length = 0.45 [m];
        }

        part def Seat;

        part def Vehicle {
            doc /* A five-seat electric car. */
            attribute curbMass :> ISQ::mass = 1750 [kg];
            part battery : Battery;
            part motor : Motor;
            part wheels : Wheel[4];
            part seats : Seat[5];
            interface batteryToMotor : PowerLine connect battery.powerOut to motor.powerIn;
        }
    }

    package Requirements {
        private import Definitions::*;

        requirement def MassRequirement {
            doc /* The curb mass shall not exceed the maximum mass. */
            subject vehicle : Vehicle;
            attribute massMax :> ISQ::mass;
            require constraint { vehicle.curbMass <= massMax }
        }

        requirement vehicleMass : MassRequirement {
            attribute :>> massMax = 2000 [kg];
        }

        requirement def BrakingRequirement {
            doc /* The vehicle shall stop within the maximum braking distance. */
            subject vehicle : Vehicle;
            attribute distanceMax :> ISQ::length;
        }

        requirement braking : BrakingRequirement {
            attribute :>> distanceMax = 40 [m];
        }
    }

    package Behavior {
        attribute def Start;
        attribute def Stop;
        attribute def Charge;

        action def Drive {
            action prepare;
            action accelerate;
            action cruise;
            action brake;
            first prepare then accelerate;
            first accelerate then cruise;
            first cruise then brake;
        }

        state def VehicleStates {
            entry; then parked;
            state parked;
            state driving;
            state charging;
            transition first parked accept Start then driving;
            transition first driving accept Stop then parked;
            transition first parked accept Charge then charging;
            transition first charging accept Stop then parked;
        }
    }

    package Configurations {
        private import Definitions::*;
        private import Requirements::*;

        part myCar : Vehicle;

        satisfy vehicleMass by myCar;
        satisfy braking by myCar;
    }
}
