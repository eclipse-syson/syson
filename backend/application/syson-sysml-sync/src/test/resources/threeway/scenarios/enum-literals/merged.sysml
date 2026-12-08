package Fleet {
    enum def Color {
        enum red;
        enum green;
        enum blue;
        enum black;
    }

    part def Car {
        attribute color : Color;
        attribute roofColor : Color;
    }
}
