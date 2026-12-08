package Fleet {
    enum def Color {
        enum red;
        enum green;
        enum blue;
    }

    part def Car {
        attribute color : Color;
        attribute roofColor : Color;
    }
}
