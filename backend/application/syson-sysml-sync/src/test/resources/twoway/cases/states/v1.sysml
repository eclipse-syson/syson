package Lighting {
    attribute def SwitchOn;
    attribute def SwitchOff;

    state def LampStates {
        entry; then off;
        state off;
        state on;
        transition first off accept SwitchOn then on;
        transition first on accept SwitchOff then off;
    }
}
