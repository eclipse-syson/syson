package VehicleRequirements {
    part def Vehicle;

    requirement def MassRequirement {
        doc /* The vehicle mass shall not exceed the maximum mass. */
        subject vehicle : Vehicle;
    }
}
