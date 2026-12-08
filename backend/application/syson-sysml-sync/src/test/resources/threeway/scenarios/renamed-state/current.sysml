package Door {
    attribute def Open;
    attribute def Close;
    attribute def Lock;
    state def DoorStates {
        entry; then shut;
        state shut;
        state opened;
        transition first shut accept Open then opened;
        transition first opened accept Close then shut;
    }
}
