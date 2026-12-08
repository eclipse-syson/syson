package Fleet {
    enum def Color {
        enum red;
        enum green;
        enum blue;
    }

    part def Wheel;

    part def Car {
        attribute color : Color;
        part wheels : Wheel[4];
        part spareWheel : Wheel[0..1];
    }
}
