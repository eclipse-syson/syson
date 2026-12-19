package Repro {
    metadata def modes;
    part def Controller;
    state def Modes;
    state shared : Modes;

    part controller : Controller {
        // Case 1: exhibit state with a body
        #modes exhibit state 'Operating Modes' [1] {
            transition 'start to off' first start then off;
            state off;
            state on;
            transition 'power on' first off then on;
        }
        // Case 2: exhibit state typed by a state definition
        #modes exhibit state typed : Modes;
        // Case 3: shorthand reference to an existing state
        #modes exhibit shared;
        // Controls (serialized correctly)
        #modes state 'Plain State' { }
        #modes part sub : Controller;
        exhibit state 'Other Modes' [1] { }
    }
}
