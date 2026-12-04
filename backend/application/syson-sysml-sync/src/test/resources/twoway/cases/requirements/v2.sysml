package VehicleRequirements {
    private import ScalarValues::*;
    private import ISQ::*;
    private import SI::*;

    part def Vehicle {
        attribute mass :> ISQ::mass;
        attribute range : LengthValue;
    }

    requirement def MassRequirement {
        doc /* The curb mass of the vehicle shall not exceed the maximum mass. */
        subject vehicle : Vehicle;
        attribute massMax :> ISQ::mass;
        require constraint { vehicle.mass <= massMax }
    }

    requirement def RangeRequirement {
        doc /* The vehicle shall drive at least the minimal range on a full charge. */
        subject vehicle : Vehicle;
        attribute rangeMin : LengthValue;
        require constraint { vehicle.range >= rangeMin }
    }

    requirement vehicleMass : MassRequirement {
        attribute :>> massMax = 1800 [kg];
    }

    requirement vehicleRange : RangeRequirement {
        attribute :>> rangeMin = 400 [km];
    }

    part myCar : Vehicle;

    satisfy vehicleMass by myCar;
}
