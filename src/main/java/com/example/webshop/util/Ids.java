package com.example.webshop.util;

import com.example.webshop.exception.ResourceNotFoundException;
import org.bson.types.ObjectId;

/** Helpers for converting between String ids (used in URLs and DTOs) and MongoDB ObjectId references. */
public final class Ids {

    private Ids() {
    }

    /** Returns the ObjectId or null when the value is empty or not a valid ObjectId. */
    public static ObjectId parse(String id) {
        return id != null && ObjectId.isValid(id) ? new ObjectId(id) : null;
    }

    /** Returns the ObjectId or reports the resource as not found when the value is not a valid ObjectId. */
    public static ObjectId require(String id, String notFoundMessageKey) {
        ObjectId objectId = parse(id);
        if (objectId == null) {
            throw new ResourceNotFoundException(notFoundMessageKey);
        }
        return objectId;
    }

    public static String toString(ObjectId id) {
        return id == null ? null : id.toHexString();
    }
}
