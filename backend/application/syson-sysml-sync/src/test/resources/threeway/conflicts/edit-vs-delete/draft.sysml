package VehicleRequirements {
    part def Vehicle;
    requirement def MassRequirement {
        subject vehicle : Vehicle;
    }
    requirement def RangeRequirement {
        doc /* The vehicle shall drive 500 km on a full charge. */
        subject vehicle : Vehicle;
    }
}
