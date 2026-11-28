package Door {
    attribute def Open;
    attribute def Close;
    attribute def Lock;
    state def DoorStates {
        entry; then closed;
        state closed;
        state opened;
        state locked;
        transition first closed accept Open then opened;
        transition first opened accept Close then closed;
        transition first closed accept Lock then locked;
    }
}
