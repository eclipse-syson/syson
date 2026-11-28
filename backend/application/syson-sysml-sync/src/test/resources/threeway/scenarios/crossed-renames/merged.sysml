package Factory {
    part def Arm;
    part def Belt;
    part line {
        part robot : Arm;
        part conveyor : Belt;
        part belt : Belt;
    }
}
