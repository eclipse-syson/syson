package Factory {
    part def Robot;
    part def Conveyor;
    part line {
        part robot : Robot;
    }
}
