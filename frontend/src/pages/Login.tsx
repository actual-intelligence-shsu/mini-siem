import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import "../css/Login.css";
import { get_user_login, type User } from "../api/auth";
import title from "../assets/login_textheart.svg";
import titleIntro from "../assets/clearBarb.gif";

const titleIntroDurationMs = 8500;

type login_account = {
  c_user: (user: User) => void;
};

export default function Login({ c_user }: login_account){
  const [showTitleIntro, setShowTitleIntro] = useState(
    () => !window.matchMedia("(prefers-reduced-motion: reduce)").matches
  );
  const [titleIntroLoaded, setTitleIntroLoaded] = useState(false);
  const [username, Username] = useState("");
  const [password, Password] = useState("");
  const [error, issue] = useState("");
  const [loading, Loading] = useState(false);

  useEffect(() => {
    if (!showTitleIntro || !titleIntroLoaded) return;

    const timer = window.setTimeout(
      () => setShowTitleIntro(false),
      titleIntroDurationMs
    );
    return () => window.clearTimeout(timer);
  }, [showTitleIntro, titleIntroLoaded]);

  async function submit_login(event: FormEvent<HTMLFormElement>){

    event.preventDefault();
    issue("")
    Loading(true);

    try {
      const user = await get_user_login(username.trim(),password);

      c_user(user);
    } catch (err) {
      if(err instanceof Error){
        issue(err.message);
      } else {
        issue("Login failed.");
      }
    } finally {
      Loading(false);
    }
  }
  return(
    <main className="login">
      <div className="form_body">
        <div className="title-stage">
          <img
            className={`title${showTitleIntro ? " title-hidden" : ""}`}
            src={title}
            alt="Barbie Dream SOC"
          />
          {showTitleIntro && (
            <img
              className="title-animation"
              src={titleIntro}
              alt=""
              aria-hidden="true"
              onLoad={() => setTitleIntroLoaded(true)}
              onError={() => setShowTitleIntro(false)}
            />
          )}
        </div>
        <form className="form" onSubmit={submit_login}>
          <div className="login_fields">
            <div className="login_label">
              <label htmlFor="username">Username:</label>
              <input
                id="username"
                type="text"
                value={username}
                onChange={e => {
                    Username(e.target.value)}}
                autoComplete="username"
                disabled={loading}
                required
              />
            </div>
            <div className="login_label">
              <label htmlFor="password">Password:</label>
              <input
                id="password"
                type="password"
                value={password}
                onChange={e => Password(e.target.value)}
                autoComplete="current-password"
                disabled={loading}
                required
              />
            </div>
          </div>
            {error && (
              <p className="login_error" role="alert">
                {error}
              </p>
              )}

            <div className="login_button">
              <button type="submit" className="signin_button" disabled={loading}>
                {loading ? "Signing In..." : "Sign in"}
              </button>
            </div>
        </form>
      </div>
    </main>
  );
}
