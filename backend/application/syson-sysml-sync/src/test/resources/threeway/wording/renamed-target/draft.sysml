package Kitchen {
    part def Oven;

    part kitchen {
        part oven : Oven;
    }

    comment about kitchen::oven /* Check the door seal. */
}
