package Vehicles {
    view view1 : StandardViewDefinitions::GeneralView {
        expose Vehicle;
        expose SportsCar;
    }
    part def Vehicle;
    part def SportsCar :> Vehicle;
}
