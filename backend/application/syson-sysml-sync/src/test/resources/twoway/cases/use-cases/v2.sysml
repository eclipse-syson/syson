package Mission {
    part def Drone;
    part def Operator;
    part def Customer;

    use case def Survey {
        subject drone : Drone;
        actor operator : Operator;
        objective {
            doc /* Map the whole area at a 5 cm resolution. */
        }
    }

    use case def Deliver {
        subject drone : Drone;
        actor operator : Operator;
        actor customer : Customer;
    }

    use case survey : Survey;
    use case delivery : Deliver;
}
