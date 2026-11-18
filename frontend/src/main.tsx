import { StrictMode, useState, useEffect } from 'react'
import './css/index.css';
import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom';
import { createRoot } from 'react-dom/client'
import Login from './pages/Login';
import { get_user_info, type User} from './api/auth';


function App() {
  const [user, User] = useState<User | null>(null);

  useEffect(()=> {
    let active = false;

    get_user_info().then((currentUser) => {
      if (!active){
        User(currentUser);
      }
    }).catch((error) => {
      console.log(error);
      if(!active){
        User(null);
      }
    })
    return () => {
      active = true;
    };

    }, []);

  return (
    <Routes>
      <Route
        path="/"
        element={
        user
          ? <Navigate to="/dashboard" replace />
          :<Login c_user={User} />
        }
      />

      <Route
        path="/dashboard"
        element={
          user
            ? <h1>Dashboard Place Holder</h1>
            : <Navigate to="/" replace />
        }
      />

    </Routes>
  );
}
createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <BrowserRouter>
      <App />
    </BrowserRouter>
  </StrictMode>
);


