export type User = {
  userId: number;
  username: string;
  role: string;
};

function get_user_cookie(){
  const cookie = document.cookie.split('; ')
    for (let i = 0; i < cookie.length; i++) {
      if (cookie[i].startsWith('XSRF-TOKEN=')) {
        return decodeURIComponent(cookie[i].substring(11));
      }
    }
  return ""
}

export async function get_user_login(username:string, password:string): Promise<User> {
  const cookie = get_user_cookie();

  const headers: Record<string, string> = {
    "content-type": "application/json",
  };

  if(cookie){
    headers["X-XSRF-TOKEN"] = cookie;
  }

  const response = await fetch("/api/v1/session/login",{
    method: "POST",
    credentials: "include",
    headers: headers,
    body: JSON.stringify({username,password})
  });

  if(response.status === 401){
    throw new Error(response.statusText);
  }

  if(response.status === 403){
    throw new Error(response.statusText);
  }

  if(response.status === 429){
    throw new Error(response.statusText);
  }
  return await response.json() as User;
}

export async function get_user_logout(){
  const cookie = get_user_cookie();
  const headers: Record<string, string> = {};

  if(cookie) {
    headers["X-XSRF-TOKEN"] = cookie;
  }

  const response = await fetch("/api/v1/session/logout",{
    method: "POST",
    credentials: "include",
    headers: headers
  })
  if(!response.ok){
    throw new Error("");
  }
}

export async function get_user_info(): Promise<User | null> {
  const response = await fetch("/api/v1/session/me",{
    method: "GET",
    credentials: "include"
  });

  if(response.status === 401){
    throw new Error(response.statusText);
  }
  if(response.status === 403){
    throw new Error(response.statusText);
  }
  return await response.json() as User;
}
