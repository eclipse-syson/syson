package Fleet {
    part def Machine;
    part def Vehicle;
    part def RoadVehicle :> Vehicle;
    part def Car :> RoadVehicle;
}
