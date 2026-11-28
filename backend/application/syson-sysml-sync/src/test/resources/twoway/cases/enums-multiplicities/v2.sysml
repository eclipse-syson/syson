package Fleet {
    enum def Color {
        enum red;
        enum green;
        enum black;
        enum blue;
    }

    part def Wheel;

    part def Car {
        attribute color : Color;
        attribute paint : Color = Color::black;
        part wheels : Wheel[3..6];
        part spareWheel : Wheel[1];
    }
}
