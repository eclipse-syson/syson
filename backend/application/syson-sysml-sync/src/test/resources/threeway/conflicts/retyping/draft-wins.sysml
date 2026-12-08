package PowerTrain {
    part def Engine;
    part def ElectricEngine :> Engine;
    part def HybridEngine :> Engine;

    part def Car {
        part engine : ElectricEngine;
    }
}
