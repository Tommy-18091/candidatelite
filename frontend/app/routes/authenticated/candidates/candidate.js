import Route from '@ember/routing/route';

/** The page loads the candidate itself; the route only passes the id. */
export default class CandidateRoute extends Route {
  model(params) {
    return { id: params.candidate_id };
  }
}
