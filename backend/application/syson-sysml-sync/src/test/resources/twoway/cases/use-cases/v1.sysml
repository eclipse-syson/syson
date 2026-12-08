package Mission {
    part def Drone;
    part def Operator;

    use case def Survey {
        subject drone : Drone;
        actor operator : Operator;
        objective {
            doc /* Map the whole area. */
        }
    }

    use case survey : Survey;
}
