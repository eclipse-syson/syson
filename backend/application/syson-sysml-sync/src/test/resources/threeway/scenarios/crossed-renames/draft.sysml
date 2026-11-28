package Factory {
    part def Arm;
    part def Conveyor;
    part line {
        part robot : Arm;
        part conveyor : Conveyor;
    }
}
