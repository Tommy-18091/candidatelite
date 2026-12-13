package com.candidatelite.factory;

import com.candidatelite.dispatcher.ApiRequest;
import com.candidatelite.dispatcher.ApiResponse;

/** One API operation implemented by a controller method. */
@FunctionalInterface
public interface ControllerAction {
    ApiResponse handle(ApiRequest request) throws Exception;
}
