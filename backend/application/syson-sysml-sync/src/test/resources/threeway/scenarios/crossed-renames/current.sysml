package Factory {
    part def Robot;
    part def Belt;
    part line {
        part robot : Robot;
        part belt : Belt;
    }
}
